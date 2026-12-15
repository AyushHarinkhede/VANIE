package com.vanie.ai.update

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * In-app APK updater that fetches verified updates in the background, exposes
 * sanitized progress state (without exposing source URLs/paths to the UI),
 * verifies package identity/version/signature, replaces cached APKs cleanly,
 * and launches Android's package installer on user demand.
 */
class VanieAppUpdater(
    private val context: Context,
    activity: Activity? = null
) {
    data class RemoteVersionInfo(
        val versionName: String = "",
        val versionCode: Long = 0L
    )

    data class UpdateUiState(
        val status: String = "idle",
        val progress: Int = 0,
        val message: String = "Tap Check for Update to fetch the latest VANIE APK.",
        val currentVersionName: String = "",
        val currentVersionCode: Long = 0L,
        val remoteVersionName: String = "",
        val remoteVersionCode: Long = 0L,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
        val updateAvailable: Boolean = false,
        val readyToInstall: Boolean = false
    )

    private data class ResolvedPackageSource(
        val primaryUrl: String,
        val candidateUrls: List<String>,
        val totalBytes: Long,
        val versionName: String,
        val versionCode: Long
    )

    private val appContext = context.applicationContext
    private var activityRef: WeakReference<Activity>? = activity?.let { WeakReference(it) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    private val isBusy = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var awaitingPermissionResume = false

    @Volatile
    private var pendingApkPath: String? = null

    @Volatile
    private var lastSnapshotJson: String = "{}"

    @Volatile
    var onStateChanged: ((String) -> Unit)? = null

    @Volatile
    var onUiStateChanged: ((UpdateUiState) -> Unit)? = null

    @Volatile
    private var lastUiState: UpdateUiState? = null

    private val installReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null || intent.action != ACTION_INSTALL_STATUS) return
            val statusCode = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
            val legacyStatus = intent.getIntExtra("android.content.pm.extra.LEGACY_STATUS", 0)
            val statusMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
            val apkPath = pendingApkPath ?: stagedApkFile().absolutePath
            val apkFile = File(apkPath)

            when (statusCode) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                    if (confirmIntent != null) {
                        try {
                            launchActivitySafely(confirmIntent)
                            emitState(
                                status = "installing",
                                progress = 100,
                                message = "Tap Update in the system prompt to finish installing.",
                                readyToInstall = true
                            )
                            return
                        } catch (_: Exception) {
                        }
                    }
                    if (apkFile.exists() && isZipApkMagic(apkFile)) {
                        launchFileProviderFallback(apkFile)
                    } else {
                        emitState(
                            status = "error",
                            progress = 0,
                            message = "Unable to open installer prompt. Please retry."
                        )
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    emitState(
                        status = "installing",
                        progress = 100,
                        message = "Update installed successfully!",
                        readyToInstall = false
                    )
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    emitState(
                        status = "ready",
                        progress = 100,
                        message = "Installation canceled. Tap Install Update when ready.",
                        readyToInstall = apkFile.exists()
                    )
                }
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    val isDowngrade = legacyStatus == -25 || statusMsg.contains("DOWNGRADE", ignoreCase = true)
                    val msg = if (isDowngrade) {
                        "Your device already has an equal or newer version installed."
                    } else {
                        "App signature conflict with existing install. Uninstall old build first if certificates differ."
                    }
                    emitState(status = "error", progress = 0, message = msg, readyToInstall = false)
                }
                PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    emitState(
                        status = "error",
                        progress = 0,
                        message = "Not enough free storage space to install update.",
                        readyToInstall = false
                    )
                }
                else -> {
                    emitState(
                        status = "ready",
                        progress = 100,
                        message = "Ready to install. Tap Install Update to continue.",
                        readyToInstall = apkFile.exists()
                    )
                }
            }
        }
    }

    fun getStatusJson(): String {
        if (lastSnapshotJson == "{}") {
            val (curName, curCode) = readCurrentPackageVersion()
            val staged = stagedApkFile()
            val stagedMeta = if (staged.exists() && staged.length() > MIN_APK_BYTES) {
                verifyApkArchive(staged, curCode, checkCert = false)
            } else null

            val map = buildStateMap(
                status = if (stagedMeta != null) "ready" else "idle",
                progress = if (stagedMeta != null) 100 else 0,
                message = if (stagedMeta != null) {
                    "Update ready to install (v${stagedMeta.first.ifBlank { curName }})."
                } else {
                    "Tap Check for Update to look for the latest version."
                },
                currentVersionName = curName,
                currentVersionCode = curCode,
                remoteVersionName = stagedMeta?.first ?: "",
                remoteVersionCode = stagedMeta?.second ?: 0L,
                downloadedBytes = if (stagedMeta != null) staged.length() else 0L,
                totalBytes = if (stagedMeta != null) staged.length() else -1L,
                updateAvailable = stagedMeta != null,
                readyToInstall = stagedMeta != null
            )
            lastUiState = UpdateUiState(
                status = map["status"] as String,
                progress = map["progress"] as Int,
                message = map["message"] as String,
                currentVersionName = curName,
                currentVersionCode = curCode,
                remoteVersionName = map["remoteVersionName"] as String,
                remoteVersionCode = map["remoteVersionCode"] as Long,
                downloadedBytes = map["downloadedBytes"] as Long,
                totalBytes = map["totalBytes"] as Long,
                updateAvailable = map["updateAvailable"] as Boolean,
                readyToInstall = map["readyToInstall"] as Boolean
            )
            lastSnapshotJson = gson.toJson(map)
        }
        return lastSnapshotJson
    }

    fun getCurrentUiState(): UpdateUiState {
        if (lastSnapshotJson == "{}") {
            getStatusJson()
        }
        return lastUiState ?: UpdateUiState(
            currentVersionName = readCurrentPackageVersion().first,
            currentVersionCode = readCurrentPackageVersion().second
        )
    }

    fun checkForUpdate(
        autoDownloadIfAvailable: Boolean = false,
        forceDownload: Boolean = false,
        autoInstallAfterDownload: Boolean = false
    ) {
        if (!isBusy.compareAndSet(false, true)) return
        cancelRequested.set(false)

        thread(name = "VanieCheckUpdate", isDaemon = true) {
            try {
                val (curName, curCode) = readCurrentPackageVersion()
                val installedBytes = readInstalledApkLength()
                emitState(
                    status = "checking",
                    progress = 0,
                    message = "Checking GitHub for updates...",
                    currentVersionName = curName,
                    currentVersionCode = curCode
                )

                val staged = stagedApkFile()
                val stagedMeta = if (staged.exists() && staged.length() > MIN_APK_BYTES) {
                    verifyApkArchive(staged, curCode, checkCert = true)
                } else null

                val remote = resolveRemotePackageSource()
                if (remote == null) {
                    if (stagedMeta != null) {
                        emitState(
                            status = "ready",
                            progress = 100,
                            message = "Downloaded update is ready to install.",
                            currentVersionName = curName,
                            currentVersionCode = curCode,
                            remoteVersionName = stagedMeta.first,
                            remoteVersionCode = stagedMeta.second,
                            downloadedBytes = staged.length(),
                            totalBytes = staged.length(),
                            updateAvailable = true,
                            readyToInstall = true
                        )
                    } else {
                        emitState(
                            status = "error",
                            progress = 0,
                            message = "Unable to check for updates right now. Please verify your internet connection.",
                            currentVersionName = curName,
                            currentVersionCode = curCode
                        )
                    }
                    return@thread
                }

                val hasNewerVersion = isNewerRemoteBuild(
                    curCode = curCode,
                    curName = curName,
                    installedBytes = installedBytes,
                    remoteCode = remote.versionCode,
                    remoteName = remote.versionName,
                    remoteBytes = remote.totalBytes
                )

                if (stagedMeta != null && stagedMeta.second >= remote.versionCode &&
                    (remote.totalBytes <= 0L || staged.length() == remote.totalBytes) &&
                    !forceDownload
                ) {
                    pendingApkPath = staged.absolutePath
                    emitState(
                        status = "ready",
                        progress = 100,
                        message = "Update downloaded and ready to install.",
                        currentVersionName = curName,
                        currentVersionCode = curCode,
                        remoteVersionName = remote.versionName.ifBlank { stagedMeta.first },
                        remoteVersionCode = remote.versionCode.takeIf { it > 0 } ?: stagedMeta.second,
                        downloadedBytes = staged.length(),
                        totalBytes = staged.length(),
                        updateAvailable = true,
                        readyToInstall = true
                    )
                    if (autoDownloadIfAvailable && autoInstallAfterDownload) {
                        mainHandler.post { installDownloadedUpdate() }
                    }
                    return@thread
                }

                if (!hasNewerVersion && !forceDownload) {
                    emitState(
                        status = "up_to_date",
                        progress = 0,
                        message = "VANIE is already up to date (v$curName).",
                        currentVersionName = curName,
                        currentVersionCode = curCode,
                        remoteVersionName = remote.versionName.ifBlank { curName },
                        remoteVersionCode = remote.versionCode,
                        totalBytes = remote.totalBytes,
                        updateAvailable = false,
                        readyToInstall = false
                    )
                    return@thread
                }

                if (autoDownloadIfAvailable || forceDownload) {
                    performDownload(remote, curName, curCode)
                    if (autoInstallAfterDownload && pendingApkPath != null) {
                        mainHandler.post { installDownloadedUpdate() }
                    }
                } else {
                    val verLabel = remote.versionName.ifBlank { "New build" }
                    emitState(
                        status = "available",
                        progress = 0,
                        message = "New update ready ($verLabel). Tap Update App to download.",
                        currentVersionName = curName,
                        currentVersionCode = curCode,
                        remoteVersionName = remote.versionName,
                        remoteVersionCode = remote.versionCode,
                        totalBytes = remote.totalBytes,
                        updateAvailable = true,
                        readyToInstall = false
                    )
                }
            } catch (_: InterruptedException) {
                emitState(status = "idle", progress = 0, message = "Update canceled.")
            } catch (e: Exception) {
                emitState(
                    status = "error",
                    progress = 0,
                    message = sanitizeUserMessage(e.message)
                )
            } finally {
                activeConnection = null
                isBusy.set(false)
            }
        }
    }

    fun startUpdate(forceDownload: Boolean = false, autoInstallAfterDownload: Boolean = true) {
        checkForUpdate(
            autoDownloadIfAvailable = true,
            forceDownload = forceDownload,
            autoInstallAfterDownload = autoInstallAfterDownload
        )
    }

    fun cancelUpdate(): Boolean {
        if (!isBusy.get()) return false
        cancelRequested.set(true)
        try {
            activeConnection?.disconnect()
        } catch (_: Exception) {
        }
        return true
    }

    fun installDownloadedUpdate(): Boolean {
        val apkFile = pendingApkPath?.let { File(it) }?.takeIf { it.exists() } ?: stagedApkFile()
        if (!apkFile.exists() || !isZipApkMagic(apkFile)) {
            emitState(
                status = "error",
                progress = 0,
                message = "No downloaded update found. Tap Update App to download again.",
                readyToInstall = false
            )
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            awaitingPermissionResume = true
            emitState(
                status = "needs_permission",
                progress = 100,
                message = "Allow app installs in Settings, then return to complete update.",
                downloadedBytes = apkFile.length(),
                totalBytes = apkFile.length(),
                readyToInstall = true
            )
            openUnknownSourcesSettings()
            return false
        }

        awaitingPermissionResume = false
        ensureInstallReceiverRegistered()
        emitState(
            status = "installing",
            progress = 100,
            message = "Opening system installer...",
            downloadedBytes = apkFile.length(),
            totalBytes = apkFile.length(),
            readyToInstall = true
        )

        thread(name = "VanieInstallSession", isDaemon = true) {
            val started = installViaPackageInstaller(apkFile)
            if (!started) {
                mainHandler.post {
                    launchFileProviderFallback(apkFile)
                }
            }
        }
        return true
    }

    fun onHostResume() {
        if (awaitingPermissionResume) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()) {
                awaitingPermissionResume = false
                mainHandler.postDelayed({ installDownloadedUpdate() }, 350L)
            }
        }
    }

    fun dispose() {
        cancelUpdate()
        if (receiverRegistered.compareAndSet(true, false)) {
            try {
                appContext.unregisterReceiver(installReceiver)
            } catch (_: Exception) {
            }
        }
    }

    private fun performDownload(remote: ResolvedPackageSource, curName: String, curCode: Long) {
        val dir = getUpdatesDirectory()
        val tempPart = File(dir, TEMP_PART_NAME)
        if (tempPart.exists()) tempPart.delete()

        emitState(
            status = "downloading",
            progress = 1,
            message = "Starting download...",
            currentVersionName = curName,
            currentVersionCode = curCode,
            remoteVersionName = remote.versionName,
            remoteVersionCode = remote.versionCode,
            downloadedBytes = 0L,
            totalBytes = remote.totalBytes,
            updateAvailable = true
        )

        var received = 0L
        var expectedBytes = remote.totalBytes
        var lastError: Exception? = null
        val urls = (listOf(remote.primaryUrl) + remote.candidateUrls).filter { it.isNotBlank() }.distinct()

        for (rawUrl in urls) {
            var attempt = 0
            while (attempt < 2) {
                if (cancelRequested.get()) throw InterruptedException("Canceled")
                val resume = attempt > 0 && received > 0L
                if (!resume && tempPart.exists()) {
                    tempPart.delete()
                    received = 0L
                }

                var conn: HttpURLConnection? = null
                try {
                    conn = openConnectionWithRedirects(
                        urlStr = appendCacheBuster(rawUrl),
                        method = "GET",
                        rangeHeader = if (resume) "bytes=$received-" else null,
                        timeoutMs = 20_000
                    )
                    activeConnection = conn

                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Server returned status $code")
                    }
                    val contentType = conn.contentType?.lowercase(Locale.US) ?: ""
                    if (contentType.contains("text/html")) {
                        throw IllegalStateException("Unexpected web response instead of update package")
                    }

                    val contentLen = conn.contentLengthLong
                    if (code == HttpURLConnection.HTTP_PARTIAL && resume) {
                        if (expectedBytes <= 0L && contentLen > 0L) expectedBytes = received + contentLen
                    } else {
                        received = 0L
                        if (tempPart.exists()) tempPart.delete()
                        if (contentLen > 0L) expectedBytes = contentLen
                    }

                    var lastEmitMs = 0L
                    BufferedInputStream(conn.inputStream, 65_536).use { input ->
                        FileOutputStream(tempPart, code == HttpURLConnection.HTTP_PARTIAL && resume).use { output ->
                            val buf = ByteArray(32_768)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (cancelRequested.get()) throw InterruptedException("Canceled")
                                output.write(buf, 0, read)
                                received += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 200L) {
                                    lastEmitMs = now
                                    val pct = if (expectedBytes > 0L) {
                                        ((received * 100.0) / expectedBytes).roundToInt().coerceIn(1, 99)
                                    } else {
                                        50
                                    }
                                    emitState(
                                        status = "downloading",
                                        progress = pct,
                                        message = "Downloading update... $pct%",
                                        currentVersionName = curName,
                                        currentVersionCode = curCode,
                                        remoteVersionName = remote.versionName,
                                        remoteVersionCode = remote.versionCode,
                                        downloadedBytes = received,
                                        totalBytes = expectedBytes,
                                        updateAvailable = true
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (received > MIN_APK_BYTES) {
                        lastError = null
                        break
                    } else {
                        throw IllegalStateException("Downloaded package is incomplete")
                    }
                } catch (ie: InterruptedException) {
                    tempPart.delete()
                    throw ie
                } catch (ex: Exception) {
                    lastError = ex
                    attempt++
                } finally {
                    conn?.disconnect()
                    activeConnection = null
                }
            }
            if (lastError == null && received > MIN_APK_BYTES) break
        }

        if (lastError != null || !tempPart.exists()) {
            tempPart.delete()
            throw IllegalStateException(sanitizeUserMessage(lastError?.message))
        }

        if (expectedBytes > 0L && received != expectedBytes) {
            tempPart.delete()
            throw IllegalStateException("Download incomplete. Please try again.")
        }

        emitState(
            status = "verifying",
            progress = 100,
            message = "Verifying update package...",
            currentVersionName = curName,
            currentVersionCode = curCode,
            remoteVersionName = remote.versionName,
            remoteVersionCode = remote.versionCode,
            downloadedBytes = received,
            totalBytes = received,
            updateAvailable = true
        )

        val verified = verifyApkArchive(tempPart, curCode, checkCert = true)
            ?: run {
                tempPart.delete()
                throw IllegalStateException("Update verification failed or signature is incompatible with installed app.")
            }

        // Remove old cached APKs before placing the new update cleanly
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".apk", ignoreCase = true) && f.absolutePath != tempPart.absolutePath) {
                f.delete()
            }
        }

        val finalFile = stagedApkFile()
        if (finalFile.exists()) finalFile.delete()
        if (!tempPart.renameTo(finalFile)) {
            tempPart.copyTo(finalFile, overwrite = true)
            tempPart.delete()
        }

        pendingApkPath = finalFile.absolutePath
        emitState(
            status = "ready",
            progress = 100,
            message = "Update ready! Tap Install Update to replace old version.",
            currentVersionName = curName,
            currentVersionCode = curCode,
            remoteVersionName = remote.versionName.ifBlank { verified.first },
            remoteVersionCode = remote.versionCode.takeIf { it > 0L } ?: verified.second,
            downloadedBytes = finalFile.length(),
            totalBytes = finalFile.length(),
            updateAvailable = true,
            readyToInstall = true
        )
    }

    private fun resolveRemotePackageSource(): ResolvedPackageSource? {
        var latestSha = ""
        var releaseCandidate: ResolvedPackageSource? = null
        val latch1 = CountDownLatch(2)

        thread(name = "VanieCheckRelease", isDaemon = true) {
            try {
                releaseCandidate = fetchLatestReleaseSource()
            } finally {
                latch1.countDown()
            }
        }
        thread(name = "VanieCheckCommit", isDaemon = true) {
            try {
                latestSha = fetchLatestMainSha()
            } finally {
                latch1.countDown()
            }
        }
        try {
            latch1.await(8, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }

        var meta = RemoteVersionInfo()
        var treeBytes = -1L
        var probedUrl: String? = null
        var probedSize = -1L

        val candidateUrls = buildCandidateUrls(latestSha)
        val latch2 = CountDownLatch(3)

        thread(name = "VanieCheckVersion", isDaemon = true) {
            try {
                meta = fetchRemoteGradleMetadata(latestSha)
            } finally {
                latch2.countDown()
            }
        }
        thread(name = "VanieCheckTree", isDaemon = true) {
            try {
                treeBytes = fetchTreeApkSize(latestSha)
            } finally {
                latch2.countDown()
            }
        }
        thread(name = "VanieProbePackage", isDaemon = true) {
            try {
                for (u in candidateUrls) {
                    val sz = probeUrlSize(appendCacheBuster(u))
                    if (sz != null && sz > MIN_APK_BYTES) {
                        probedUrl = u
                        probedSize = sz
                        break
                    }
                }
            } finally {
                latch2.countDown()
            }
        }
        try {
            latch2.await(10, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }

        val bestRelease = releaseCandidate
        if (bestRelease != null && (probedUrl == null || bestRelease.versionCode > meta.versionCode)) {
            return bestRelease.copy(
                versionName = bestRelease.versionName.ifBlank { meta.versionName },
                versionCode = maxOf(bestRelease.versionCode, meta.versionCode)
            )
        }

        val chosenUrl = probedUrl ?: bestRelease?.primaryUrl ?: return null
        val finalSize = when {
            treeBytes > MIN_APK_BYTES -> treeBytes
            probedSize > MIN_APK_BYTES -> probedSize
            else -> bestRelease?.totalBytes ?: -1L
        }

        return ResolvedPackageSource(
            primaryUrl = chosenUrl,
            candidateUrls = (listOf(chosenUrl) + candidateUrls + listOfNotNull(bestRelease?.primaryUrl)).distinct(),
            totalBytes = finalSize,
            versionName = meta.versionName.ifBlank { bestRelease?.versionName ?: "" },
            versionCode = maxOf(meta.versionCode, bestRelease?.versionCode ?: 0L)
        )
    }

    private fun buildCandidateUrls(sha: String): List<String> {
        val list = mutableListOf<String>()
        if (sha.isNotBlank()) {
            list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/$sha/$APK_REPO_PATH")
            list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/raw/$sha/$APK_REPO_PATH")
            list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/$sha/$APK_ROOT_FALLBACK")
        }
        list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/main/$APK_REPO_PATH")
        list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/raw/main/$APK_REPO_PATH")
        list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/main/$APK_ROOT_FALLBACK")
        list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/releases/latest/download/$APK_FILE_NAME")
        return list
    }

    private fun fetchLatestReleaseSource(): ResolvedPackageSource? {
        return try {
            val conn = openConnectionWithRedirects(
                "$API_HOST/repos/$REPO_OWNER/$REPO_NAME/releases/latest",
                "GET",
                accept = "application/vnd.github+json",
                timeoutMs = 7000
            )
            try {
                if (conn.responseCode !in 200..299) return null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JsonParser.parseString(body).asJsonObject
                val tag = root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val assets = root.getAsJsonArray("assets") ?: return null
                for (el in assets) {
                    val asset = el.asJsonObject
                    val name = asset.get("name")?.asString ?: ""
                    val url = asset.get("browser_download_url")?.asString ?: ""
                    val size = asset.get("size")?.asLong ?: -1L
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank() && size > MIN_APK_BYTES) {
                        val parsedVer = parseReleaseTagVersionCode(tag)
                        return ResolvedPackageSource(
                            primaryUrl = url,
                            candidateUrls = listOf(url),
                            totalBytes = size,
                            versionName = tag.removePrefix("v"),
                            versionCode = parsedVer
                        )
                    }
                }
                null
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLatestMainSha(): String {
        return try {
            val conn = openConnectionWithRedirects(
                appendCacheBuster("$API_HOST/repos/$REPO_OWNER/$REPO_NAME/commits/main?per_page=1"),
                "GET",
                accept = "application/vnd.github+json",
                timeoutMs = 7000
            )
            try {
                if (conn.responseCode !in 200..299) return ""
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                JsonParser.parseString(body).asJsonObject.get("sha")?.asString?.trim() ?: ""
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun fetchRemoteGradleMetadata(sha: String): RemoteVersionInfo {
        val ref = sha.ifBlank { "main" }
        val url = "$RAW_HOST/$REPO_OWNER/$REPO_NAME/$ref/$GRADLE_FILE_PATH"
        return try {
            val conn = openConnectionWithRedirects(appendCacheBuster(url), "GET", timeoutMs = 8000)
            try {
                if (conn.responseCode !in 200..299) return RemoteVersionInfo()
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                parseGradleVersionMetadata(text)
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            RemoteVersionInfo()
        }
    }

    private fun fetchTreeApkSize(sha: String): Long {
        if (sha.isBlank()) return -1L
        return try {
            val conn = openConnectionWithRedirects(
                "$API_HOST/repos/$REPO_OWNER/$REPO_NAME/contents/$APK_REPO_PATH?ref=$sha",
                "GET",
                accept = "application/vnd.github+json",
                timeoutMs = 7000
            )
            try {
                if (conn.responseCode !in 200..299) return -1L
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                JsonParser.parseString(body).asJsonObject.get("size")?.asLong ?: -1L
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun probeUrlSize(urlStr: String): Long? {
        try {
            val head = openConnectionWithRedirects(urlStr, "HEAD", timeoutMs = 6000)
            try {
                if (head.responseCode in 200..299) {
                    val len = head.contentLengthLong
                    if (len > MIN_APK_BYTES) return len
                }
            } finally {
                head.disconnect()
            }
        } catch (_: Exception) {
        }

        return try {
            val range = openConnectionWithRedirects(urlStr, "GET", rangeHeader = "bytes=0-0", timeoutMs = 7000)
            try {
                val code = range.responseCode
                if (code == HttpURLConnection.HTTP_PARTIAL || code in 200..299) {
                    val contentRange = range.getHeaderField("Content-Range") ?: ""
                    val totalFromRange = contentRange.substringAfter('/', "").trim().toLongOrNull()
                    if (totalFromRange != null && totalFromRange > MIN_APK_BYTES) return totalFromRange
                    val len = range.contentLengthLong
                    if (len > MIN_APK_BYTES) return len
                }
                null
            } finally {
                range.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openConnectionWithRedirects(
        urlStr: String,
        method: String,
        rangeHeader: String? = null,
        accept: String? = null,
        timeoutMs: Int = 10_000
    ): HttpURLConnection {
        var current = urlStr
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "VANIE-Updater/3.1")
                if (rangeHeader != null) setRequestProperty("Range", rangeHeader)
                if (accept != null) setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Invalid redirect")
                current = URL(URL(current), location).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun verifyApkArchive(
        file: File,
        currentCode: Long,
        checkCert: Boolean
    ): Pair<String, Long>? {
        if (!file.exists() || file.length() <= MIN_APK_BYTES || !isZipApkMagic(file)) {
            return null
        }
        return try {
            val pm = appContext.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val pkgInfo = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return null
            if (pkgInfo.packageName != appContext.packageName) return null

            val apkCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            if (apkCode < currentCode) return null

            if (checkCert && !signaturesMatchInstalled(pm, pkgInfo)) {
                return null
            }
            val verName = pkgInfo.versionName ?: ""
            verName to apkCode
        } catch (_: Exception) {
            null
        }
    }

    private fun signaturesMatchInstalled(pm: PackageManager, downloadedInfo: PackageInfo): Boolean {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val installedInfo = pm.getPackageInfo(appContext.packageName, flags)
            val installedHashes = extractSignatureHashes(installedInfo)
            val downloadedHashes = extractSignatureHashes(downloadedInfo)
            installedHashes.isNotEmpty() && downloadedHashes.isNotEmpty() &&
                installedHashes.any { it in downloadedHashes }
        } catch (_: Exception) {
            false
        }
    }

    private fun extractSignatureHashes(info: PackageInfo): Set<String> {
        val out = mutableSetOf<String>()
        val md = MessageDigest.getInstance("SHA-256")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val sigs = signingInfo?.apkContentsSigners ?: signingInfo?.signingCertificateHistory
            sigs?.forEach { sig ->
                out.add(md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) })
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.forEach { sig ->
                out.add(md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) })
            }
        }
        return out
    }

    private fun installViaPackageInstaller(apkFile: File): Boolean {
        return try {
            val installer = appContext.packageManager.packageInstaller
            val sizeBytes = apkFile.length()
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(appContext.packageName)
                setSize(sizeBytes)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("vanie_base.apk", 0L, sizeBytes).use { out ->
                    BufferedInputStream(FileInputStream(apkFile), 65_536).use { inp ->
                        val buf = ByteArray(32_768)
                        var r: Int
                        while (inp.read(buf).also { r = it } != -1) {
                            out.write(buf, 0, r)
                        }
                        out.flush()
                        session.fsync(out)
                    }
                }
                val statusIntent = Intent(ACTION_INSTALL_STATUS).apply {
                    setPackage(appContext.packageName)
                }
                val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(
                    appContext,
                    sessionId and 0x7FFFFFFF,
                    statusIntent,
                    piFlags
                )
                session.commit(pi.intentSender)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchFileProviderFallback(apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.provider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("VANIE Update", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }
            launchActivitySafely(intent)
            emitState(
                status = "installing",
                progress = 100,
                message = "Confirm installation in the Android prompt to update VANIE.",
                readyToInstall = true
            )
            true
        } catch (_: Exception) {
            emitState(
                status = "error",
                progress = 0,
                message = "Could not launch system installer on this device.",
                readyToInstall = true
            )
            false
        }
    }

    private fun launchActivitySafely(intent: Intent) {
        val act = activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        if (act != null) {
            act.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    private fun openUnknownSourcesSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appContext.packageName}"))
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            }
            launchActivitySafely(intent)
        } catch (_: Exception) {
        }
    }

    private fun ensureInstallReceiverRegistered() {
        if (receiverRegistered.compareAndSet(false, true)) {
            try {
                ContextCompat.registerReceiver(
                    appContext,
                    installReceiver,
                    IntentFilter(ACTION_INSTALL_STATUS),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            } catch (_: Exception) {
                receiverRegistered.set(false)
            }
        }
    }

    private fun getUpdatesDirectory(): File {
        val base = appContext.getExternalFilesDir(null) ?: appContext.cacheDir
        val dir = File(base, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun stagedApkFile(): File = File(getUpdatesDirectory(), APK_FILE_NAME)

    private fun readCurrentPackageVersion(): Pair<String, Long> {
        return try {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            (info.versionName ?: "1.0") to code
        } catch (_: Exception) {
            "1.0" to 1L
        }
    }

    private fun readInstalledApkLength(): Long {
        return try {
            val src = appContext.applicationInfo?.sourceDir ?: return -1L
            File(src).takeIf { it.exists() }?.length() ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun isZipApkMagic(file: File): Boolean {
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                fis.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun emitState(
        status: String,
        progress: Int,
        message: String,
        currentVersionName: String = readCurrentPackageVersion().first,
        currentVersionCode: Long = readCurrentPackageVersion().second,
        remoteVersionName: String = "",
        remoteVersionCode: Long = 0L,
        downloadedBytes: Long = 0L,
        totalBytes: Long = -1L,
        updateAvailable: Boolean = false,
        readyToInstall: Boolean = pendingApkPath?.let { File(it).exists() } ?: false
    ) {
        val cleanMsg = sanitizeUserMessage(message)
        val clampedProgress = progress.coerceIn(0, 100)
        val payload = buildStateMap(
            status = status,
            progress = clampedProgress,
            message = cleanMsg,
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            remoteVersionName = remoteVersionName,
            remoteVersionCode = remoteVersionCode,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            updateAvailable = updateAvailable,
            readyToInstall = readyToInstall
        )
        val uiState = UpdateUiState(
            status = status,
            progress = clampedProgress,
            message = cleanMsg,
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            remoteVersionName = remoteVersionName,
            remoteVersionCode = remoteVersionCode,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            updateAvailable = updateAvailable,
            readyToInstall = readyToInstall
        )
        val json = gson.toJson(payload)
        lastUiState = uiState
        lastSnapshotJson = json
        mainHandler.post {
            onStateChanged?.invoke(json)
            onUiStateChanged?.invoke(uiState)
        }
    }

    private fun buildStateMap(
        status: String,
        progress: Int,
        message: String,
        currentVersionName: String,
        currentVersionCode: Long,
        remoteVersionName: String,
        remoteVersionCode: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        updateAvailable: Boolean,
        readyToInstall: Boolean
    ): Map<String, Any> {
        return mapOf(
            "status" to status,
            "progress" to progress,
            "message" to message,
            "currentVersionName" to currentVersionName,
            "currentVersionCode" to currentVersionCode,
            "remoteVersionName" to remoteVersionName,
            "remoteVersionCode" to remoteVersionCode,
            "downloadedBytes" to downloadedBytes,
            "totalBytes" to totalBytes,
            "updateAvailable" to updateAvailable,
            "readyToInstall" to readyToInstall
        )
    }

    companion object {
        private const val ACTION_INSTALL_STATUS = "com.vanie.ai.ACTION_UPDATE_INSTALL_STATUS"
        private const val REPO_OWNER = "AyushHarinkhede"
        private const val REPO_NAME = "VANIE"
        private const val APK_REPO_PATH = "app/build/outputs/apk/debug/app-debug.apk"
        private const val APK_ROOT_FALLBACK = "VANIE.apk"
        private const val GRADLE_FILE_PATH = "app/build.gradle.kts"
        private const val APK_FILE_NAME = "VANIE-update.apk"
        private const val TEMP_PART_NAME = "VANIE-update.apk.part"
        private const val MIN_APK_BYTES = 1_000_000L

        private const val API_HOST = "https://api.github.com"
        private const val RAW_HOST = "https://raw.githubusercontent.com"
        private const val WEB_HOST = "https://github.com"

        fun parseGradleVersionMetadata(gradleText: String): RemoteVersionInfo {
            val codeMatch = Regex("""(?m)\bversionCode\s*=\s*(\d+)""").find(gradleText)
            val nameMatch = Regex("""(?m)\bversionName\s*=\s*"([^"]+)"""").find(gradleText)
            val code = codeMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val name = nameMatch?.groupValues?.getOrNull(1)?.trim() ?: ""
            return RemoteVersionInfo(versionName = name, versionCode = code)
        }

        fun parseReleaseTagVersionCode(tag: String): Long {
            val digits = Regex("(\\d+)").findAll(tag).map { it.value.toLongOrNull() ?: 0L }.toList()
            if (digits.isEmpty()) return 0L
            return when (digits.size) {
                1 -> digits[0]
                2 -> digits[0] * 100 + digits[1]
                else -> digits[0] * 10_000 + digits[1] * 100 + digits[2]
            }
        }

        fun isNewerRemoteBuild(
            curCode: Long,
            curName: String,
            installedBytes: Long,
            remoteCode: Long,
            remoteName: String,
            remoteBytes: Long
        ): Boolean {
            if (remoteCode > curCode) return true
            if (remoteCode in 1L until curCode) return false
            if (remoteName.isNotBlank() && curName.isNotBlank() && remoteName != curName) return true
            if (remoteBytes > MIN_APK_BYTES && installedBytes > 0L && remoteBytes != installedBytes) return true
            return false
        }

        fun sanitizeUserMessage(raw: String?): String {
            val text = raw?.trim().orEmpty()
            if (text.isBlank()) return "Update check failed. Check your connection and try again."
            val lower = text.lowercase(Locale.US)
            if (lower.contains("github") || lower.contains("http://") || lower.contains("https://") ||
                lower.contains("app/build") || lower.contains(".apk") && lower.contains("/")
            ) {
                return "Unable to complete update download right now. Please try again."
            }
            if (lower.contains("unknownhost") || lower.contains("timeout") || lower.contains("failed to connect")) {
                return "Internet connection unavailable. Please connect and retry."
            }
            return text
        }

        private fun appendCacheBuster(urlStr: String): String {
            val sep = if (urlStr.contains("?")) "&" else "?"
            return "${urlStr}${sep}_t=${System.currentTimeMillis()}"
        }
    }
}
