package com.vanie.ai.update

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.vanie.ai.R
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * In-app APK updater for https://github.com/AyushHarinkhede/VANIE
 * targeting app/build/outputs/apk/debug/app-debug.apk on main:
 * - Multi-source GitHub resolution (Commits-by-path REST API + rate-limit-free Atom feed + immutable commit-SHA raw CDN)
 * - Cryptographic Git Blob SHA-1 & APK cert verification (detects same-version rebuilds accurately)
 * - Chunked HTTP Range resume across retries/pauses with live transfer speed (MB/s) & ETA
 * - Post-update install receipt + auto-cleanup of stale cached APKs
 * - Seamless Android PackageInstaller session (API 31+ low-friction) + FileProvider fallback + ongoing notification
 */
class VanieAppUpdater(
    private val context: Context,
    activity: Activity? = null
) {
    data class RemoteVersionInfo(
        val versionName: String = "",
        val versionCode: Long = 0L
    )

    data class RemoteApkCommitInfo(
        val commitSha: String = "",
        val commitTitle: String = "",
        val commitDateIso: String = ""
    )

    data class UpdateUiState(
        val status: String = "idle",
        val progress: Int = 0,
        val message: String = "Check for the latest VANIE update.",
        val currentVersionName: String = "",
        val currentVersionCode: Long = 0L,
        val remoteVersionName: String = "",
        val remoteVersionCode: Long = 0L,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
        val updateAvailable: Boolean = false,
        val readyToInstall: Boolean = false,
        val installedCommitShort: String = "",
        val remoteCommitShort: String = "",
        val remoteBlobShaShort: String = "",
        val releaseNotes: String = "",
        val updatedAtLabel: String = "",
        val downloadSpeedBytesPerSec: Long = 0L,
        val etaSeconds: Long = -1L,
        val autoDownloadOnWifi: Boolean = false,
        val justUpdatedToBanner: String = "",
        val signatureMismatch: Boolean = false
    )

    private data class ResolvedPackageSource(
        val primaryUrl: String,
        val candidateUrls: List<String>,
        val totalBytes: Long,
        val versionName: String,
        val versionCode: Long,
        val commitSha: String = "",
        val blobSha: String = "",
        val releaseNotes: String = "",
        val updatedAtLabel: String = ""
    )

    private data class InstalledPackageSnapshot(
        val versionName: String,
        val versionCode: Long,
        val lastUpdateTime: Long,
        val installedBytes: Long,
        val sourcePath: String
    )

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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

    private val installCallbackReceived = AtomicBoolean(false)
    private val installFallbackWatchdog = Runnable {
        if (!installCallbackReceived.get()) {
            val apkFile = pendingApkPath?.let { File(it) } ?: stagedApkFile()
            if (apkFile.exists() && isZipApkMagic(apkFile)) {
                launchFileProviderFallback(apkFile)
            }
        }
    }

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
            installCallbackReceived.set(true)
            mainHandler.removeCallbacks(installFallbackWatchdog)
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
                                message = "Tap Update in the Android prompt to replace VANIE.",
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
                            message = "Unable to open system installer prompt. Please retry."
                        )
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    val banner = finalizePendingInstallReceipt(readInstalledSnapshot())
                    cleanupStagedArtifacts(deleteApk = true, deletePart = true)
                    pendingApkPath = null
                    cancelProgressNotification()
                    emitState(
                        status = "up_to_date",
                        progress = 100,
                        message = banner.ifBlank { "VANIE updated and replaced cleanly!" },
                        readyToInstall = false,
                        justUpdatedToBanner = banner
                    )
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    clearPendingInstallReceipt()
                    emitState(
                        status = "ready",
                        progress = 100,
                        message = "Installation canceled. Tap Install & Replace when ready.",
                        readyToInstall = apkFile.exists()
                    )
                }
                PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    clearPendingInstallReceipt()
                    val isDowngrade = legacyStatus == -25 || statusMsg.contains("DOWNGRADE", ignoreCase = true)
                    val msg = if (isDowngrade) {
                        "Your device already has an equal or newer version installed."
                    } else {
                        "App signature differs from installed build. Uninstall old VANIE first to install this build."
                    }
                    emitState(
                        status = "error",
                        progress = 0,
                        message = msg,
                        readyToInstall = false,
                        signatureMismatch = !isDowngrade
                    )
                }
                PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    clearPendingInstallReceipt()
                    emitState(
                        status = "error",
                        progress = 0,
                        message = "Not enough free storage space to install update.",
                        readyToInstall = false
                    )
                }
                else -> {
                    if (apkFile.exists() && isZipApkMagic(apkFile)) {
                        launchFileProviderFallback(apkFile)
                    } else {
                        emitState(
                            status = "ready",
                            progress = 100,
                            message = "Ready to install. Tap Install & Replace to continue.",
                            readyToInstall = apkFile.exists()
                        )
                    }
                }
            }
        }
    }

    fun isAutoDownloadOnWifiEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_DOWNLOAD_WIFI, false)

    fun setAutoDownloadOnWifi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD_WIFI, enabled).apply()
        val current = getCurrentUiState()
        emitState(
            status = current.status,
            progress = current.progress,
            message = current.message,
            currentVersionName = current.currentVersionName,
            currentVersionCode = current.currentVersionCode,
            remoteVersionName = current.remoteVersionName,
            remoteVersionCode = current.remoteVersionCode,
            downloadedBytes = current.downloadedBytes,
            totalBytes = current.totalBytes,
            updateAvailable = current.updateAvailable,
            readyToInstall = current.readyToInstall,
            remoteCommitShort = current.remoteCommitShort,
            remoteBlobShaShort = current.remoteBlobShaShort,
            releaseNotes = current.releaseNotes,
            updatedAtLabel = current.updatedAtLabel,
            downloadSpeedBytesPerSec = current.downloadSpeedBytesPerSec,
            etaSeconds = current.etaSeconds,
            justUpdatedToBanner = current.justUpdatedToBanner,
            signatureMismatch = current.signatureMismatch
        )
    }

    fun dismissJustUpdatedBanner() {
        prefs.edit().remove(KEY_JUST_UPDATED_BANNER).apply()
        val current = getCurrentUiState()
        if (current.justUpdatedToBanner.isNotBlank()) {
            emitState(
                status = current.status,
                progress = current.progress,
                message = current.message,
                currentVersionName = current.currentVersionName,
                currentVersionCode = current.currentVersionCode,
                remoteVersionName = current.remoteVersionName,
                remoteVersionCode = current.remoteVersionCode,
                downloadedBytes = current.downloadedBytes,
                totalBytes = current.totalBytes,
                updateAvailable = current.updateAvailable,
                readyToInstall = current.readyToInstall,
                remoteCommitShort = current.remoteCommitShort,
                remoteBlobShaShort = current.remoteBlobShaShort,
                releaseNotes = current.releaseNotes,
                updatedAtLabel = current.updatedAtLabel,
                downloadSpeedBytesPerSec = current.downloadSpeedBytesPerSec,
                etaSeconds = current.etaSeconds,
                justUpdatedToBanner = "",
                signatureMismatch = current.signatureMismatch
            )
        }
    }

    fun getStatusJson(): String {
        if (lastSnapshotJson == "{}") {
            val snap = readInstalledSnapshot()
            val justUpdatedBanner = reconcilePostUpdateLightweight(snap)
            val staged = stagedApkFile()
            val stagedMeta = if (staged.exists() && staged.length() > MIN_APK_BYTES) {
                verifyApkArchive(staged, snap.versionCode, checkCert = false)
            } else null

            val stagedRemoteVer = prefs.getString(KEY_STAGED_VERSION_NAME, "").orEmpty()
            val stagedCommitShort = prefs.getString(KEY_STAGED_COMMIT_SHA, "").orEmpty().take(7)
            val stagedBlobShort = prefs.getString(KEY_STAGED_BLOB_SHA, "").orEmpty().take(7)
            val stagedNotes = prefs.getString(KEY_STAGED_NOTES, "").orEmpty()
            val stagedUpdated = prefs.getString(KEY_STAGED_UPDATED_AT, "").orEmpty()
            val installedCommitShort = getValidInstalledCommitSha(snap).take(7)

            if (stagedMeta != null) {
                pendingApkPath = staged.absolutePath
            }

            val ui = UpdateUiState(
                status = if (stagedMeta != null) "ready" else "idle",
                progress = if (stagedMeta != null) 100 else 0,
                message = when {
                    stagedMeta != null ->
                        "Update ready to install (v${stagedMeta.first.ifBlank { stagedRemoteVer.ifBlank { snap.versionName } }})."
                    justUpdatedBanner.isNotBlank() -> justUpdatedBanner
                    else -> "Check for the latest VANIE update."
                },
                currentVersionName = snap.versionName,
                currentVersionCode = snap.versionCode,
                remoteVersionName = stagedMeta?.first?.ifBlank { stagedRemoteVer } ?: "",
                remoteVersionCode = stagedMeta?.second ?: 0L,
                downloadedBytes = if (stagedMeta != null) staged.length() else 0L,
                totalBytes = if (stagedMeta != null) staged.length() else -1L,
                updateAvailable = stagedMeta != null,
                readyToInstall = stagedMeta != null,
                installedCommitShort = installedCommitShort,
                remoteCommitShort = stagedCommitShort,
                remoteBlobShaShort = stagedBlobShort,
                releaseNotes = stagedNotes,
                updatedAtLabel = stagedUpdated,
                autoDownloadOnWifi = isAutoDownloadOnWifiEnabled(),
                justUpdatedToBanner = justUpdatedBanner
            )
            lastUiState = ui
            lastSnapshotJson = gson.toJson(uiStateToMap(ui))
        }
        return lastSnapshotJson
    }

    fun getCurrentUiState(): UpdateUiState {
        if (lastSnapshotJson == "{}") {
            getStatusJson()
        }
        return lastUiState ?: UpdateUiState(
            currentVersionName = readCurrentPackageVersion().first,
            currentVersionCode = readCurrentPackageVersion().second,
            autoDownloadOnWifi = isAutoDownloadOnWifiEnabled()
        )
    }

    fun checkForUpdate(
        autoDownloadIfAvailable: Boolean = false,
        forceDownload: Boolean = false,
        autoInstallAfterDownload: Boolean = false,
        respectWifiAutoSetting: Boolean = false,
        onCheckFinished: ((UpdateUiState) -> Unit)? = null
    ) {
        if (!isBusy.compareAndSet(false, true)) {
            onCheckFinished?.invoke(getCurrentUiState())
            return
        }
        cancelRequested.set(false)

        thread(name = "VanieCheckUpdate", isDaemon = true) {
            var latestState: UpdateUiState = getCurrentUiState()
            try {
                val snap = readInstalledSnapshot()
                val justUpdatedBanner = reconcilePostUpdateLightweight(snap)
                val installedBlobSha = getOrComputeInstalledBlobSha(snap)
                val recordedCommitSha = getValidInstalledCommitSha(snap)
                val installedShort = recordedCommitSha.ifBlank { installedBlobSha }.take(7)

                val staged = stagedApkFile()
                var stagedMeta = if (staged.exists() && staged.length() > MIN_APK_BYTES) {
                    verifyApkArchive(staged, snap.versionCode, checkCert = true)
                } else null
                if (staged.exists() && stagedMeta == null) {
                    cleanupStagedArtifacts(deleteApk = true, deletePart = false)
                    pendingApkPath = null
                }
                var stagedBlobSha = if (stagedMeta != null) {
                    getOrComputeFileBlobSha(staged).orEmpty()
                } else ""

                // Clean up staged APK if it identically matches what is already installed
                if (stagedMeta != null && installedBlobSha.isNotBlank() &&
                    stagedBlobSha.equals(installedBlobSha, ignoreCase = true)
                ) {
                    cleanupStagedArtifacts(deleteApk = true, deletePart = false)
                    pendingApkPath = null
                    stagedMeta = null
                    stagedBlobSha = ""
                }

                latestState = emitState(
                    status = "checking",
                    progress = 0,
                    message = "Checking for the latest update...",
                    currentVersionName = snap.versionName,
                    currentVersionCode = snap.versionCode,
                    installedCommitShort = installedShort,
                    justUpdatedToBanner = justUpdatedBanner
                )

                val remote = resolveRemotePackageSource()
                prefs.edit().putLong(KEY_LAST_CHECKED_MS, System.currentTimeMillis()).apply()

                if (remote == null) {
                    latestState = if (stagedMeta != null) {
                        pendingApkPath = staged.absolutePath
                        emitState(
                            status = "ready",
                            progress = 100,
                            message = "Offline check failed, but a verified update is already ready to install.",
                            currentVersionName = snap.versionName,
                            currentVersionCode = snap.versionCode,
                            remoteVersionName = stagedMeta.first,
                            remoteVersionCode = stagedMeta.second,
                            downloadedBytes = staged.length(),
                            totalBytes = staged.length(),
                            updateAvailable = true,
                            readyToInstall = true,
                            installedCommitShort = installedShort,
                            remoteCommitShort = prefs.getString(KEY_STAGED_COMMIT_SHA, "").orEmpty().take(7),
                            remoteBlobShaShort = stagedBlobSha.take(7),
                            releaseNotes = prefs.getString(KEY_STAGED_NOTES, "").orEmpty(),
                            updatedAtLabel = prefs.getString(KEY_STAGED_UPDATED_AT, "").orEmpty(),
                            justUpdatedToBanner = justUpdatedBanner
                        )
                    } else {
                        emitState(
                            status = "error",
                            progress = 0,
                            message = "Internet connection unavailable. Check your connection and try again.",
                            currentVersionName = snap.versionName,
                            currentVersionCode = snap.versionCode,
                            installedCommitShort = installedShort,
                            justUpdatedToBanner = justUpdatedBanner
                        )
                    }
                    onCheckFinished?.let { cb -> mainHandler.post { cb(latestState) } }
                    return@thread
                }

                // Discard stale staged APK if remote has moved to a newer version/blob/commit
                val stagedCommitSha = prefs.getString(KEY_STAGED_COMMIT_SHA, "").orEmpty()
                val stagedMatchesRemote = stagedMeta != null &&
                    stagedMeta.second >= remote.versionCode &&
                    (
                        (remote.blobSha.isNotBlank() && stagedBlobSha.equals(remote.blobSha, ignoreCase = true)) ||
                            (remote.commitSha.isNotBlank() && stagedCommitSha.equals(remote.commitSha, ignoreCase = true))
                    ) &&
                    (remote.totalBytes <= 0L || staged.length() == remote.totalBytes)

                if (stagedMeta != null && !stagedMatchesRemote &&
                    (remote.blobSha.isNotBlank() || remote.commitSha.isNotBlank() || remote.versionCode > stagedMeta.second)
                ) {
                    cleanupStagedArtifacts(deleteApk = true, deletePart = false)
                    pendingApkPath = null
                    stagedMeta = null
                }

                val hasNewerVersion = isNewerRemoteBuild(
                    curCode = snap.versionCode,
                    curName = snap.versionName,
                    installedBytes = snap.installedBytes,
                    remoteCode = remote.versionCode,
                    remoteName = remote.versionName,
                    remoteBytes = remote.totalBytes,
                    installedBlobSha = installedBlobSha,
                    remoteBlobSha = remote.blobSha,
                    recordedCommitSha = recordedCommitSha,
                    remoteCommitSha = remote.commitSha
                )

                if (stagedMeta != null && stagedMatchesRemote && !forceDownload && hasNewerVersion) {
                    pendingApkPath = staged.absolutePath
                    saveStagedMetadata(remote)
                    latestState = emitState(
                        status = "ready",
                        progress = 100,
                        message = "Latest update verified and ready to install.",
                        currentVersionName = snap.versionName,
                        currentVersionCode = snap.versionCode,
                        remoteVersionName = remote.versionName.ifBlank { stagedMeta.first },
                        remoteVersionCode = remote.versionCode.takeIf { it > 0L } ?: stagedMeta.second,
                        downloadedBytes = staged.length(),
                        totalBytes = staged.length(),
                        updateAvailable = true,
                        readyToInstall = true,
                        installedCommitShort = installedShort,
                        remoteCommitShort = remote.commitSha.take(7),
                        remoteBlobShaShort = remote.blobSha.take(7),
                        releaseNotes = remote.releaseNotes,
                        updatedAtLabel = remote.updatedAtLabel,
                        justUpdatedToBanner = justUpdatedBanner
                    )
                    if (autoDownloadIfAvailable && autoInstallAfterDownload) {
                        mainHandler.post { installDownloadedUpdate() }
                    }
                    onCheckFinished?.let { cb -> mainHandler.post { cb(latestState) } }
                    return@thread
                }

                if (!hasNewerVersion && !forceDownload) {
                    // Self-heal installed commit receipt if blob matches remote repo APK
                    if (remote.blobSha.isNotBlank() &&
                        installedBlobSha.equals(remote.blobSha, ignoreCase = true) &&
                        remote.commitSha.isNotBlank()
                    ) {
                        saveInstalledReceipt(
                            lastUpdateTime = snap.lastUpdateTime,
                            commitSha = remote.commitSha,
                            blobSha = remote.blobSha,
                            versionName = snap.versionName,
                            versionCode = snap.versionCode
                        )
                    }
                    latestState = emitState(
                        status = "up_to_date",
                        progress = 0,
                        message = "VANIE is up to date.",
                        currentVersionName = snap.versionName,
                        currentVersionCode = snap.versionCode,
                        remoteVersionName = remote.versionName.ifBlank { snap.versionName },
                        remoteVersionCode = remote.versionCode,
                        totalBytes = remote.totalBytes,
                        updateAvailable = false,
                        readyToInstall = false,
                        installedCommitShort = remote.commitSha.ifBlank { installedShort }.take(7),
                        remoteCommitShort = remote.commitSha.take(7),
                        remoteBlobShaShort = remote.blobSha.take(7),
                        releaseNotes = remote.releaseNotes,
                        updatedAtLabel = remote.updatedAtLabel,
                        justUpdatedToBanner = justUpdatedBanner
                    )
                    onCheckFinished?.let { cb -> mainHandler.post { cb(latestState) } }
                    return@thread
                }

                val shouldAutoDownloadOnWifi = respectWifiAutoSetting && isAutoDownloadOnWifiEnabled() && isOnWifi()
                if (autoDownloadIfAvailable || forceDownload || shouldAutoDownloadOnWifi) {
                    performDownload(remote, snap, installedShort, justUpdatedBanner)
                    latestState = getCurrentUiState()
                    if (autoInstallAfterDownload && pendingApkPath != null) {
                        mainHandler.post { installDownloadedUpdate() }
                    }
                } else {
                    latestState = emitState(
                        status = "available",
                        progress = 0,
                        message = "A new update is ready to download.",
                        currentVersionName = snap.versionName,
                        currentVersionCode = snap.versionCode,
                        remoteVersionName = remote.versionName,
                        remoteVersionCode = remote.versionCode,
                        totalBytes = remote.totalBytes,
                        updateAvailable = true,
                        readyToInstall = false,
                        installedCommitShort = installedShort,
                        remoteCommitShort = remote.commitSha.take(7),
                        remoteBlobShaShort = remote.blobSha.take(7),
                        releaseNotes = remote.releaseNotes,
                        updatedAtLabel = remote.updatedAtLabel,
                        justUpdatedToBanner = justUpdatedBanner
                    )
                }
            } catch (_: InterruptedException) {
                latestState = emitState(
                    status = "idle",
                    progress = 0,
                    message = "Update paused. Partial download kept so you can resume anytime."
                )
                cancelProgressNotification()
            } catch (e: SignatureMismatchException) {
                latestState = emitState(
                    status = "error",
                    progress = 0,
                    message = e.message ?: "App signature differs from installed VANIE.",
                    readyToInstall = false,
                    signatureMismatch = true
                )
                cancelProgressNotification()
            } catch (e: Exception) {
                latestState = emitState(
                    status = "error",
                    progress = 0,
                    message = sanitizeUserMessage(e.message)
                )
                cancelProgressNotification()
            } finally {
                activeConnection = null
                isBusy.set(false)
                onCheckFinished?.let { cb -> mainHandler.post { cb(latestState) } }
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
                message = "No verified APK found locally. Tap Replace Latest to download again.",
                readyToInstall = false
            )
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            awaitingPermissionResume = true
            emitState(
                status = "needs_permission",
                progress = 100,
                message = "Allow VANIE to install updates in Settings, then return here.",
                downloadedBytes = apkFile.length(),
                totalBytes = apkFile.length(),
                readyToInstall = true
            )
            openUnknownSourcesSettings()
            return false
        }

        val snap = readInstalledSnapshot()
        val stagedCommit = prefs.getString(KEY_STAGED_COMMIT_SHA, "").orEmpty()
        val stagedBlob = prefs.getString(KEY_STAGED_BLOB_SHA, "").orEmpty()
        val stagedVerName = prefs.getString(KEY_STAGED_VERSION_NAME, "").orEmpty()
        val stagedVerCode = prefs.getLong(KEY_STAGED_VERSION_CODE, 0L)
        savePendingInstallReceipt(
            prevUpdateTime = snap.lastUpdateTime,
            commitSha = stagedCommit,
            blobSha = stagedBlob,
            versionName = stagedVerName,
            versionCode = stagedVerCode
        )

        awaitingPermissionResume = false
        installCallbackReceived.set(false)
        ensureInstallReceiverRegistered()
        emitState(
            status = "installing",
            progress = 100,
            message = "Preparing Android package replacement...",
            downloadedBytes = apkFile.length(),
            totalBytes = apkFile.length(),
            readyToInstall = true
        )

        mainHandler.removeCallbacks(installFallbackWatchdog)
        mainHandler.postDelayed(installFallbackWatchdog, 3200L)
        thread(name = "VanieInstallSession", isDaemon = true) {
            val started = installViaPackageInstaller(apkFile)
            if (!started) {
                mainHandler.removeCallbacks(installFallbackWatchdog)
                mainHandler.post {
                    launchFileProviderFallback(apkFile)
                }
            }
        }
        return true
    }

    fun onHostResume() {
        val snap = readInstalledSnapshot()
        val banner = reconcilePostUpdateLightweight(snap)
        if (banner.isNotBlank() && lastUiState?.justUpdatedToBanner != banner) {
            emitState(
                status = "up_to_date",
                progress = 100,
                message = banner,
                currentVersionName = snap.versionName,
                currentVersionCode = snap.versionCode,
                installedCommitShort = getValidInstalledCommitSha(snap).take(7),
                readyToInstall = false,
                justUpdatedToBanner = banner
            )
        }
        if (awaitingPermissionResume) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()) {
                awaitingPermissionResume = false
                mainHandler.postDelayed({ installDownloadedUpdate() }, 350L)
            }
        }
    }

    fun dispose() {
        mainHandler.removeCallbacks(installFallbackWatchdog)
        cancelUpdate()
        if (receiverRegistered.compareAndSet(true, false)) {
            try {
                appContext.unregisterReceiver(installReceiver)
            } catch (_: Exception) {
            }
        }
    }

    private fun performDownload(
        remote: ResolvedPackageSource,
        snap: InstalledPackageSnapshot,
        installedShort: String,
        justUpdatedBanner: String
    ) {
        val dir = getUpdatesDirectory()
        val tempPart = File(dir, TEMP_PART_NAME)
        val metaFile = File(dir, TEMP_META_NAME)
        val metaSignature = buildPartMetaSignature(remote.commitSha, remote.blobSha, remote.totalBytes)

        var canResumeExisting = false
        if (tempPart.exists() && metaFile.exists()) {
            val existingMeta = try {
                metaFile.readText().trim()
            } catch (_: Exception) {
                ""
            }
            val partLen = tempPart.length()
            canResumeExisting = existingMeta == metaSignature &&
                metaSignature.isNotBlank() &&
                partLen > 4L &&
                isZipApkMagic(tempPart) &&
                (remote.totalBytes <= 0L || partLen < remote.totalBytes)
        }

        if (!canResumeExisting) {
            if (tempPart.exists()) tempPart.delete()
            if (metaFile.exists()) metaFile.delete()
            try {
                metaFile.writeText(metaSignature)
            } catch (_: Exception) {
            }
        }

        var received = if (canResumeExisting) tempPart.length() else 0L
        var expectedBytes = remote.totalBytes
        val initialPct = if (expectedBytes > 0L && received > 0L) {
            ((received * 100.0) / expectedBytes).roundToInt().coerceIn(1, 99)
        } else {
            1
        }

        emitState(
            status = "downloading",
            progress = initialPct,
            message = if (received > 0L) "Resuming download at $initialPct%..." else "Connecting to download latest APK...",
            currentVersionName = snap.versionName,
            currentVersionCode = snap.versionCode,
            remoteVersionName = remote.versionName,
            remoteVersionCode = remote.versionCode,
            downloadedBytes = received,
            totalBytes = expectedBytes,
            updateAvailable = true,
            installedCommitShort = installedShort,
            remoteCommitShort = remote.commitSha.take(7),
            remoteBlobShaShort = remote.blobSha.take(7),
            releaseNotes = remote.releaseNotes,
            updatedAtLabel = remote.updatedAtLabel,
            justUpdatedToBanner = justUpdatedBanner
        )
        postProgressNotification("Downloading VANIE update...", initialPct, indeterminate = expectedBytes <= 0L)

        var lastError: Exception? = null
        val urls = (listOf(remote.primaryUrl) + remote.candidateUrls).filter { it.isNotBlank() }.distinct()
        val sessionNonce = System.currentTimeMillis()

        for (rawUrl in urls) {
            // Keep URL invariant across Range retries when pointing at an immutable commit SHA
            val requestUrl = if (isImmutableShaUrl(rawUrl)) {
                rawUrl
            } else {
                appendStableCacheBuster(rawUrl, sessionNonce)
            }

            var attempt = 0
            while (attempt < 3) {
                if (cancelRequested.get()) throw InterruptedException("Canceled")
                val wantResume = received > 0L
                var conn: HttpURLConnection? = null
                try {
                    conn = openConnectionWithRedirects(
                        urlStr = requestUrl,
                        method = "GET",
                        rangeHeader = if (wantResume) "bytes=$received-" else null,
                        timeoutMs = 25_000
                    )
                    activeConnection = conn

                    val code = conn.responseCode
                    if (code == 416 && wantResume) {
                        conn.disconnect()
                        received = 0L
                        if (tempPart.exists()) tempPart.delete()
                        attempt++
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("Server returned status $code")
                    }
                    val contentType = conn.contentType?.lowercase(Locale.US) ?: ""
                    if (contentType.contains("text/html")) {
                        throw IllegalStateException("Unexpected web response instead of update package")
                    }

                    val contentLen = conn.contentLengthLong
                    val appendMode = (code == HttpURLConnection.HTTP_PARTIAL && wantResume)
                    if (appendMode) {
                        if (expectedBytes <= 0L && contentLen > 0L) {
                            expectedBytes = received + contentLen
                        }
                    } else {
                        received = 0L
                        if (tempPart.exists()) tempPart.delete()
                        if (contentLen > 0L) expectedBytes = contentLen
                    }

                    var lastEmitMs = 0L
                    var lastNotifyMs = 0L
                    var speedWindowStartMs = System.currentTimeMillis()
                    var speedWindowBytes = 0L
                    var currentSpeedBps = 0L

                    BufferedInputStream(conn.inputStream, 65_536).use { input ->
                        FileOutputStream(tempPart, appendMode).use { output ->
                            val buf = ByteArray(32_768)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (cancelRequested.get()) throw InterruptedException("Canceled")
                                output.write(buf, 0, read)
                                received += read
                                speedWindowBytes += read

                                val now = System.currentTimeMillis()
                                val windowElapsedMs = now - speedWindowStartMs
                                if (windowElapsedMs >= 650L) {
                                    currentSpeedBps = ((speedWindowBytes * 1000.0) / windowElapsedMs).toLong().coerceAtLeast(1L)
                                    speedWindowStartMs = now
                                    speedWindowBytes = 0L
                                }

                                if (now - lastEmitMs >= 220L) {
                                    lastEmitMs = now
                                    val pct = if (expectedBytes > 0L) {
                                        ((received * 100.0) / expectedBytes).roundToInt().coerceIn(1, 99)
                                    } else {
                                        50
                                    }
                                    val etaSec = if (expectedBytes > received && currentSpeedBps > 0L) {
                                        ((expectedBytes - received) / currentSpeedBps).coerceAtLeast(1L)
                                    } else {
                                        -1L
                                    }
                                    val progressMsg = formatTransferProgressLabel(
                                        downloadedBytes = received,
                                        totalBytes = expectedBytes,
                                        bytesPerSec = currentSpeedBps,
                                        etaSeconds = etaSec
                                    )
                                    emitState(
                                        status = "downloading",
                                        progress = pct,
                                        message = progressMsg,
                                        currentVersionName = snap.versionName,
                                        currentVersionCode = snap.versionCode,
                                        remoteVersionName = remote.versionName,
                                        remoteVersionCode = remote.versionCode,
                                        downloadedBytes = received,
                                        totalBytes = expectedBytes,
                                        updateAvailable = true,
                                        installedCommitShort = installedShort,
                                        remoteCommitShort = remote.commitSha.take(7),
                                        remoteBlobShaShort = remote.blobSha.take(7),
                                        releaseNotes = remote.releaseNotes,
                                        updatedAtLabel = remote.updatedAtLabel,
                                        downloadSpeedBytesPerSec = currentSpeedBps,
                                        etaSeconds = etaSec,
                                        justUpdatedToBanner = justUpdatedBanner
                                    )
                                    if (now - lastNotifyMs >= 900L) {
                                        lastNotifyMs = now
                                        postProgressNotification(progressMsg, pct, indeterminate = expectedBytes <= 0L)
                                    }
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
                    // Preserve partial download on pause/cancel so next tap resumes cleanly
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
            throw IllegalStateException(sanitizeUserMessage(lastError?.message))
        }

        if (expectedBytes > 0L && received != expectedBytes) {
            tempPart.delete()
            metaFile.delete()
            throw IllegalStateException("Download incomplete ($received / $expectedBytes bytes). Please retry.")
        }

        emitState(
            status = "verifying",
            progress = 100,
            message = "Verifying the downloaded update...",
            currentVersionName = snap.versionName,
            currentVersionCode = snap.versionCode,
            remoteVersionName = remote.versionName,
            remoteVersionCode = remote.versionCode,
            downloadedBytes = received,
            totalBytes = received,
            updateAvailable = true,
            installedCommitShort = installedShort,
            remoteCommitShort = remote.commitSha.take(7),
            remoteBlobShaShort = remote.blobSha.take(7),
            releaseNotes = remote.releaseNotes,
            updatedAtLabel = remote.updatedAtLabel,
            justUpdatedToBanner = justUpdatedBanner
        )

        if (remote.blobSha.isNotBlank()) {
            val actualBlobSha = computeGitBlobSha1(tempPart)
            if (actualBlobSha == null || !actualBlobSha.equals(remote.blobSha, ignoreCase = true)) {
                tempPart.delete()
                metaFile.delete()
                throw IllegalStateException("Downloaded APK checksum did not match GitHub build. Please retry.")
            }
        }

        val verified = verifyApkArchiveDetailed(tempPart, snap.versionCode)
        when (verified) {
            is ArchiveCheckResult.Valid -> Unit
            is ArchiveCheckResult.InvalidArchive -> {
                tempPart.delete()
                metaFile.delete()
                throw IllegalStateException("Downloaded package archive is corrupted. Please retry.")
            }
            is ArchiveCheckResult.WrongPackage -> {
                tempPart.delete()
                metaFile.delete()
                throw IllegalStateException("Remote APK belongs to a different application package.")
            }
            is ArchiveCheckResult.Downgrade -> {
                tempPart.delete()
                metaFile.delete()
                throw IllegalStateException("Remote build (${verified.apkCode}) is older than installed (${snap.versionCode}).")
            }
            is ArchiveCheckResult.SignatureConflict -> {
                tempPart.delete()
                metaFile.delete()
                throw SignatureMismatchException(
                    "Downloaded v${verified.verName} uses a different signing key than your installed VANIE. Uninstall the old build first or re-sign with the same key."
                )
            }
        }

        // Remove old cached APKs and partial metadata before staging cleanly
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.absolutePath != tempPart.absolutePath &&
                (f.name.endsWith(".apk", ignoreCase = true) || f.name.endsWith(".meta", ignoreCase = true))
            ) {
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
        saveStagedMetadata(remote)
        postReadyNotification(remote.versionName.ifBlank { verified.verName })

        emitState(
            status = "ready",
            progress = 100,
            message = "Update verified! Tap Install & Replace to update VANIE.",
            currentVersionName = snap.versionName,
            currentVersionCode = snap.versionCode,
            remoteVersionName = remote.versionName.ifBlank { verified.verName },
            remoteVersionCode = remote.versionCode.takeIf { it > 0L } ?: verified.verCode,
            downloadedBytes = finalFile.length(),
            totalBytes = finalFile.length(),
            updateAvailable = true,
            readyToInstall = true,
            installedCommitShort = installedShort,
            remoteCommitShort = remote.commitSha.take(7),
            remoteBlobShaShort = remote.blobSha.take(7),
            releaseNotes = remote.releaseNotes,
            updatedAtLabel = remote.updatedAtLabel,
            justUpdatedToBanner = justUpdatedBanner
        )
    }

    private fun resolveRemotePackageSource(): ResolvedPackageSource? {
        // Phase 1: Discover latest commit touching app-debug.apk (REST API + rate-limit-free Atom fallback) + optional releases
        var pathCommit = RemoteApkCommitInfo()
        var branchSha = ""
        var releaseCandidate: ResolvedPackageSource? = null
        val latch1 = CountDownLatch(3)

        thread(name = "VanieApkCommit", isDaemon = true) {
            try {
                pathCommit = fetchLatestApkCommit() ?: fetchLatestApkCommitFromAtom() ?: RemoteApkCommitInfo()
            } finally {
                latch1.countDown()
            }
        }
        thread(name = "VanieMainCommit", isDaemon = true) {
            try {
                branchSha = fetchLatestDefaultOrMainSha()
            } finally {
                latch1.countDown()
            }
        }
        thread(name = "VanieCheckRelease", isDaemon = true) {
            try {
                releaseCandidate = fetchLatestReleaseSource()
            } finally {
                latch1.countDown()
            }
        }
        try {
            latch1.await(9, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }

        val resolvedCommitSha = pathCommit.commitSha.ifBlank { branchSha }
        val metadataCommitSha = branchSha.ifBlank { resolvedCommitSha }

        // Phase 2: Resolve exact Gradle version metadata, exact Git blob SHA & byte size from ?ref=<commitSha>, plus CDN probe
        var meta = RemoteVersionInfo()
        var blobSha = ""
        var treeBytes = -1L
        var probedUrl: String? = null
        var probedSize = -1L

        val candidateUrls = buildCandidateUrls(resolvedCommitSha)
        val latch2 = CountDownLatch(3)

        thread(name = "VanieCheckVersion", isDaemon = true) {
            try {
                meta = fetchRemoteGradleMetadata(metadataCommitSha)
            } finally {
                latch2.countDown()
            }
        }
        thread(name = "VanieCheckTree", isDaemon = true) {
            try {
                val contentMeta = fetchContentApkMeta(resolvedCommitSha)
                if (contentMeta != null) {
                    blobSha = contentMeta.first
                    treeBytes = contentMeta.second
                }
            } finally {
                latch2.countDown()
            }
        }
        thread(name = "VanieProbePackage", isDaemon = true) {
            try {
                for (u in candidateUrls) {
                    val probeUrl = if (isImmutableShaUrl(u)) u else appendCacheBuster(u)
                    val sz = probeUrlSize(probeUrl)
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

        val formattedDate = formatCommitDateLabel(pathCommit.commitDateIso)
        val cleanNotes = sanitizeChangelogText(pathCommit.commitTitle)

        val bestRelease = releaseCandidate
        val releaseHasHigherSemver = bestRelease != null &&
            bestRelease.versionName.isNotBlank() &&
            meta.versionName.isNotBlank() &&
            compareVersionNames(bestRelease.versionName, meta.versionName) > 0
        val releaseMatchesRepoSemver = bestRelease != null &&
            bestRelease.versionName.isNotBlank() &&
            meta.versionName.isNotBlank() &&
            compareVersionNames(bestRelease.versionName, meta.versionName) == 0

        if (bestRelease != null && (probedUrl == null || releaseHasHigherSemver)) {
            val effectiveReleaseVerCode = if (releaseMatchesRepoSemver && meta.versionCode > 0L) meta.versionCode else 0L
            return bestRelease.copy(
                versionName = bestRelease.versionName.ifBlank { meta.versionName },
                versionCode = effectiveReleaseVerCode,
                commitSha = if (releaseMatchesRepoSemver) resolvedCommitSha else "",
                blobSha = if (releaseMatchesRepoSemver) blobSha else "",
                releaseNotes = bestRelease.releaseNotes.ifBlank { cleanNotes },
                updatedAtLabel = formattedDate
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
            versionCode = if (meta.versionCode > 0L) meta.versionCode else (bestRelease?.versionCode ?: 0L),
            commitSha = resolvedCommitSha,
            blobSha = blobSha,
            releaseNotes = cleanNotes,
            updatedAtLabel = formattedDate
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
        list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/master/$APK_REPO_PATH")
        list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/raw/main/$APK_REPO_PATH")
        list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/raw/master/$APK_REPO_PATH")
        list.add("$RAW_HOST/$REPO_OWNER/$REPO_NAME/main/$APK_ROOT_FALLBACK")
        list.add("$WEB_HOST/$REPO_OWNER/$REPO_NAME/releases/latest/download/$APK_FILE_NAME")
        return list
    }

    private fun fetchLatestApkCommit(): RemoteApkCommitInfo? {
        var best: RemoteApkCommitInfo? = null
        for (branch in listOf("main", "master")) {
            val candidate = fetchLatestApkCommitOnBranch(branch) ?: continue
            if (best == null || candidate.commitDateIso > best.commitDateIso) {
                best = candidate
            }
        }
        return best
    }

    private fun fetchLatestApkCommitOnBranch(branch: String): RemoteApkCommitInfo? {
        return try {
            val conn = openConnectionWithRedirects(
                appendCacheBuster("$API_HOST/repos/$REPO_OWNER/$REPO_NAME/commits?path=$APK_REPO_PATH&sha=$branch&per_page=1"),
                "GET",
                accept = "application/vnd.github+json",
                timeoutMs = 7000
            )
            try {
                if (conn.responseCode !in 200..299) return null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JsonParser.parseString(body).asJsonArray
                if (arr.size() == 0) return null
                val item = arr[0].asJsonObject
                val sha = item.get("sha")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val commitObj = item.getAsJsonObject("commit")
                val msg = commitObj?.get("message")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val date = commitObj?.getAsJsonObject("committer")?.get("date")?.takeIf { !it.isJsonNull }?.asString?.trim()
                    ?: commitObj?.getAsJsonObject("author")?.get("date")?.takeIf { !it.isJsonNull }?.asString?.trim()
                    ?: ""
                if (sha.isBlank()) null else RemoteApkCommitInfo(sha, msg, date)
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLatestApkCommitFromAtom(): RemoteApkCommitInfo? {
        val pathFeedUrls = listOf(
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/master/$APK_REPO_PATH.atom",
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/main/$APK_REPO_PATH.atom",
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/master/$APK_ROOT_FALLBACK.atom",
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/main/$APK_ROOT_FALLBACK.atom"
        )
        var best = findLatestAtomCommit(pathFeedUrls)
        if (best != null) return best

        val branchFeedUrls = listOf(
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/master.atom",
            "$WEB_HOST/$REPO_OWNER/$REPO_NAME/commits/main.atom"
        )
        best = findLatestAtomCommit(branchFeedUrls)
        return best
    }

    private fun findLatestAtomCommit(urls: List<String>): RemoteApkCommitInfo? {
        var best: RemoteApkCommitInfo? = null
        for (url in urls) {
            try {
                val conn = openConnectionWithRedirects(appendCacheBuster(url), "GET", timeoutMs = 7000)
                try {
                    if (conn.responseCode in 200..299) {
                        val xml = conn.inputStream.bufferedReader().use { it.readText() }
                        val parsed = parseApkCommitsAtomFeed(xml)
                        if (parsed != null && (best == null || parsed.commitDateIso > best.commitDateIso)) {
                            best = parsed
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            }
        }
        return best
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
                val title = root.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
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
                            versionCode = parsedVer,
                            releaseNotes = sanitizeChangelogText(title)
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

    private fun fetchLatestDefaultOrMainSha(): String {
        var bestSha = ""
        var bestDate = ""
        for (branch in listOf("master", "main")) {
            try {
                val conn = openConnectionWithRedirects(
                    appendCacheBuster("$API_HOST/repos/$REPO_OWNER/$REPO_NAME/commits/$branch?per_page=1"),
                    "GET",
                    accept = "application/vnd.github+json",
                    timeoutMs = 7000
                )
                try {
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val root = JsonParser.parseString(body).asJsonObject
                        val sha = root.get("sha")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val date = root.getAsJsonObject("commit")?.getAsJsonObject("committer")
                            ?.get("date")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        if (sha.isNotBlank() && (bestSha.isBlank() || date > bestDate)) {
                            bestSha = sha
                            bestDate = date
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            }
        }
        return bestSha
    }

    private fun fetchRemoteGradleMetadata(sha: String): RemoteVersionInfo {
        val refs = if (sha.isNotBlank()) listOf(sha) else listOf("master", "main")
        for (ref in refs) {
            val url = "$RAW_HOST/$REPO_OWNER/$REPO_NAME/$ref/$GRADLE_FILE_PATH"
            try {
                val reqUrl = if (sha.isNotBlank()) url else appendCacheBuster(url)
                val conn = openConnectionWithRedirects(reqUrl, "GET", timeoutMs = 8000)
                try {
                    if (conn.responseCode in 200..299) {
                        val text = conn.inputStream.bufferedReader().use { it.readText() }
                        val parsed = parseGradleVersionMetadata(text)
                        if (parsed.versionCode > 0L || parsed.versionName.isNotBlank()) return parsed
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            }
        }
        return RemoteVersionInfo()
    }

    /**
     * Fetches exact (gitBlobSha, byteSize) cleanly from Git Trees API in one call,
     * falling back to GitHub Contents API (?ref=<sha>) if tree lookup is unavailable.
     */
    private fun fetchContentApkMeta(sha: String): Pair<String, Long>? {
        if (sha.isNotBlank()) {
            try {
                val conn = openConnectionWithRedirects(
                    "$API_HOST/repos/$REPO_OWNER/$REPO_NAME/git/trees/$sha?recursive=1",
                    "GET",
                    accept = "application/vnd.github+json",
                    timeoutMs = 8000
                )
                try {
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val tree = JsonParser.parseString(body).asJsonObject.getAsJsonArray("tree")
                        if (tree != null) {
                            var fallbackRootApk: Pair<String, Long>? = null
                            for (el in tree) {
                                val entry = el.asJsonObject
                                val p = entry.get("path")?.asString
                                val blobSha = entry.get("sha")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                                val size = entry.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: -1L
                                if (p == APK_REPO_PATH && (blobSha.isNotBlank() || size > MIN_APK_BYTES)) {
                                    return blobSha to size
                                }
                                if (p == APK_ROOT_FALLBACK && (blobSha.isNotBlank() || size > MIN_APK_BYTES)) {
                                    fallbackRootApk = blobSha to size
                                }
                            }
                            if (fallbackRootApk != null) return fallbackRootApk
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            }
        }

        val refs = if (sha.isNotBlank()) listOf(sha) else listOf("master", "main")
        for (ref in refs) {
            for (path in listOf(APK_REPO_PATH, APK_ROOT_FALLBACK)) {
                try {
                    val conn = openConnectionWithRedirects(
                        "$API_HOST/repos/$REPO_OWNER/$REPO_NAME/contents/$path?ref=$ref",
                        "GET",
                        accept = "application/vnd.github+json",
                        timeoutMs = 7000
                    )
                    try {
                        if (conn.responseCode in 200..299) {
                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                            val obj = JsonParser.parseString(body).asJsonObject
                            val blobSha = obj.get("sha")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                            val size = obj.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: -1L
                            if (blobSha.isNotBlank() || size > MIN_APK_BYTES) {
                                return blobSha to size
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                } catch (_: Exception) {
                }
            }
        }
        return null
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
                setRequestProperty("User-Agent", "VANIE-Updater/3.3")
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

    private sealed class ArchiveCheckResult {
        data class Valid(val verName: String, val verCode: Long) : ArchiveCheckResult()
        object InvalidArchive : ArchiveCheckResult()
        object WrongPackage : ArchiveCheckResult()
        data class Downgrade(val apkCode: Long) : ArchiveCheckResult()
        data class SignatureConflict(val verName: String) : ArchiveCheckResult()
    }

    private class SignatureMismatchException(message: String) : IllegalStateException(message)

    private fun verifyApkArchiveDetailed(file: File, currentCode: Long): ArchiveCheckResult {
        if (!file.exists() || file.length() <= MIN_APK_BYTES || !isZipApkMagic(file)) {
            return ArchiveCheckResult.InvalidArchive
        }
        return try {
            val pm = appContext.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val pkgInfo = pm.getPackageArchiveInfo(file.absolutePath, flags)
                ?: return ArchiveCheckResult.InvalidArchive
            if (pkgInfo.packageName != appContext.packageName) {
                return ArchiveCheckResult.WrongPackage
            }
            val apkCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            if (apkCode < currentCode) {
                return ArchiveCheckResult.Downgrade(apkCode)
            }
            val verName = pkgInfo.versionName ?: ""
            if (!signaturesMatchInstalled(pm, pkgInfo)) {
                return ArchiveCheckResult.SignatureConflict(verName)
            }
            ArchiveCheckResult.Valid(verName, apkCode)
        } catch (_: Exception) {
            ArchiveCheckResult.InvalidArchive
        }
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
            try {
                installer.mySessions.filter { !it.isActive }.forEach {
                    installer.abandonSession(it.sessionId)
                }
            } catch (_: Exception) {
            }
            val sizeBytes = apkFile.length()
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(appContext.packageName)
                setSize(sizeBytes)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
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
                message = "Confirm Update in the Android prompt to replace VANIE.",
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
                // Must be RECEIVER_EXPORTED on Android 13/14+ so system PackageInstaller callbacks arrive
                ContextCompat.registerReceiver(
                    appContext,
                    installReceiver,
                    IntentFilter(ACTION_INSTALL_STATUS),
                    ContextCompat.RECEIVER_EXPORTED
                )
            } catch (_: Exception) {
                receiverRegistered.set(false)
            }
        }
    }

    private fun readInstalledSnapshot(): InstalledPackageSnapshot {
        return try {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val src = appContext.applicationInfo?.sourceDir.orEmpty()
            val len = src.takeIf { it.isNotBlank() }?.let { File(it).takeIf { f -> f.exists() }?.length() } ?: -1L
            InstalledPackageSnapshot(
                versionName = info.versionName ?: "3.6.0",
                versionCode = code,
                lastUpdateTime = info.lastUpdateTime,
                installedBytes = len,
                sourcePath = src
            )
        } catch (_: Exception) {
            InstalledPackageSnapshot("3.6.0", 1L, 0L, -1L, "")
        }
    }

    private fun readCurrentPackageVersion(): Pair<String, Long> {
        val snap = readInstalledSnapshot()
        return snap.versionName to snap.versionCode
    }

    private fun getOrComputeInstalledBlobSha(snap: InstalledPackageSnapshot): String {
        val srcFile = snap.sourcePath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
            ?: return ""
        val cachedTime = prefs.getLong(KEY_CACHED_INSTALLED_MTIME, -1L)
        val cachedLen = prefs.getLong(KEY_CACHED_INSTALLED_LEN, -1L)
        val cachedSha = prefs.getString(KEY_CACHED_INSTALLED_BLOB_SHA, "").orEmpty()
        if (cachedSha.isNotBlank() && cachedTime == snap.lastUpdateTime && cachedLen == srcFile.length()) {
            return cachedSha
        }
        val computed = computeGitBlobSha1(srcFile).orEmpty()
        if (computed.isNotBlank()) {
            prefs.edit()
                .putLong(KEY_CACHED_INSTALLED_MTIME, snap.lastUpdateTime)
                .putLong(KEY_CACHED_INSTALLED_LEN, srcFile.length())
                .putString(KEY_CACHED_INSTALLED_BLOB_SHA, computed)
                .apply()
        }
        return computed
    }

    private fun getOrComputeFileBlobSha(file: File): String? {
        if (!file.exists()) return null
        val cachedLen = prefs.getLong(KEY_STAGED_COMPUTED_LEN, -1L)
        val cachedMtime = prefs.getLong(KEY_STAGED_COMPUTED_MTIME, -1L)
        val cachedSha = prefs.getString(KEY_STAGED_COMPUTED_BLOB_SHA, "").orEmpty()
        if (cachedSha.isNotBlank() && cachedLen == file.length() && cachedMtime == file.lastModified()) {
            return cachedSha
        }
        val computed = computeGitBlobSha1(file) ?: return null
        prefs.edit()
            .putLong(KEY_STAGED_COMPUTED_LEN, file.length())
            .putLong(KEY_STAGED_COMPUTED_MTIME, file.lastModified())
            .putString(KEY_STAGED_COMPUTED_BLOB_SHA, computed)
            .apply()
        return computed
    }

    private fun getValidInstalledCommitSha(snap: InstalledPackageSnapshot): String {
        val receiptTime = prefs.getLong(KEY_RECEIPT_UPDATE_TIME, -1L)
        if (receiptTime > 0L && receiptTime == snap.lastUpdateTime) {
            return prefs.getString(KEY_RECEIPT_COMMIT_SHA, "").orEmpty()
        }
        return ""
    }

    private fun reconcilePostUpdateLightweight(snap: InstalledPackageSnapshot): String {
        val prevUpdateTime = prefs.getLong(KEY_PENDING_INSTALL_PREV_TIME, -1L)
        if (prevUpdateTime > 0L && snap.lastUpdateTime > prevUpdateTime) {
            val banner = finalizePendingInstallReceipt(snap)
            cleanupStagedArtifacts(deleteApk = true, deletePart = true)
            return banner
        }
        return prefs.getString(KEY_JUST_UPDATED_BANNER, "").orEmpty()
    }

    private fun saveInstalledReceipt(
        lastUpdateTime: Long,
        commitSha: String,
        blobSha: String,
        versionName: String,
        versionCode: Long
    ) {
        prefs.edit()
            .putLong(KEY_RECEIPT_UPDATE_TIME, lastUpdateTime)
            .putString(KEY_RECEIPT_COMMIT_SHA, commitSha)
            .putString(KEY_RECEIPT_BLOB_SHA, blobSha)
            .putString(KEY_RECEIPT_VERSION_NAME, versionName)
            .putLong(KEY_RECEIPT_VERSION_CODE, versionCode)
            .apply()
    }

    private fun savePendingInstallReceipt(
        prevUpdateTime: Long,
        commitSha: String,
        blobSha: String,
        versionName: String,
        versionCode: Long
    ) {
        prefs.edit()
            .putLong(KEY_PENDING_INSTALL_PREV_TIME, prevUpdateTime)
            .putString(KEY_PENDING_INSTALL_COMMIT_SHA, commitSha)
            .putString(KEY_PENDING_INSTALL_BLOB_SHA, blobSha)
            .putString(KEY_PENDING_INSTALL_VER_NAME, versionName)
            .putLong(KEY_PENDING_INSTALL_VER_CODE, versionCode)
            .apply()
    }

    private fun finalizePendingInstallReceipt(snap: InstalledPackageSnapshot): String {
        val commitSha = prefs.getString(KEY_PENDING_INSTALL_COMMIT_SHA, "").orEmpty()
        val blobSha = prefs.getString(KEY_PENDING_INSTALL_BLOB_SHA, "").orEmpty()
        val verName = snap.versionName.ifBlank {
            prefs.getString(KEY_PENDING_INSTALL_VER_NAME, "3.6.0").orEmpty()
        }
        val verCode = snap.versionCode.takeIf { it > 0L }
            ?: prefs.getLong(KEY_PENDING_INSTALL_VER_CODE, 0L)

        saveInstalledReceipt(snap.lastUpdateTime, commitSha, blobSha, verName, verCode)
        clearPendingInstallReceipt()

        val tag = commitSha.take(7).takeIf { it.isNotBlank() }?.let { " • build $it" } ?: ""
        val banner = "Updated to VANIE v$verName$tag!"
        prefs.edit().putString(KEY_JUST_UPDATED_BANNER, banner).apply()
        return banner
    }

    private fun clearPendingInstallReceipt() {
        prefs.edit()
            .remove(KEY_PENDING_INSTALL_PREV_TIME)
            .remove(KEY_PENDING_INSTALL_COMMIT_SHA)
            .remove(KEY_PENDING_INSTALL_BLOB_SHA)
            .remove(KEY_PENDING_INSTALL_VER_NAME)
            .remove(KEY_PENDING_INSTALL_VER_CODE)
            .apply()
    }

    private fun saveStagedMetadata(remote: ResolvedPackageSource) {
        prefs.edit()
            .putString(KEY_STAGED_COMMIT_SHA, remote.commitSha)
            .putString(KEY_STAGED_BLOB_SHA, remote.blobSha)
            .putString(KEY_STAGED_VERSION_NAME, remote.versionName)
            .putLong(KEY_STAGED_VERSION_CODE, remote.versionCode)
            .putString(KEY_STAGED_NOTES, remote.releaseNotes)
            .putString(KEY_STAGED_UPDATED_AT, remote.updatedAtLabel)
            .apply()
    }

    private fun cleanupStagedArtifacts(deleteApk: Boolean, deletePart: Boolean) {
        val dir = getUpdatesDirectory()
        if (deleteApk) {
            File(dir, APK_FILE_NAME).takeIf { it.exists() }?.delete()
            prefs.edit()
                .remove(KEY_STAGED_COMMIT_SHA)
                .remove(KEY_STAGED_BLOB_SHA)
                .remove(KEY_STAGED_VERSION_NAME)
                .remove(KEY_STAGED_VERSION_CODE)
                .remove(KEY_STAGED_NOTES)
                .remove(KEY_STAGED_UPDATED_AT)
                .remove(KEY_STAGED_COMPUTED_LEN)
                .remove(KEY_STAGED_COMPUTED_MTIME)
                .remove(KEY_STAGED_COMPUTED_BLOB_SHA)
                .apply()
        }
        if (deletePart) {
            File(dir, TEMP_PART_NAME).takeIf { it.exists() }?.delete()
            File(dir, TEMP_META_NAME).takeIf { it.exists() }?.delete()
        }
    }

    private fun isOnWifi(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun ensureUpdateNotificationChannel(): NotificationManager? {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            nm.getNotificationChannel(UPDATE_CHANNEL_ID) == null
        ) {
            val ch = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "VANIE App Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows background APK download and install progress"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        return nm
    }

    private fun postProgressNotification(text: String, progress: Int, indeterminate: Boolean) {
        if (!canPostNotifications()) return
        try {
            val nm = ensureUpdateNotificationChannel() ?: return
            val notif = NotificationCompat.Builder(appContext, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vanie_notification)
                .setContentTitle("VANIE Update")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(100, progress.coerceIn(0, 100), indeterminate)
                .build()
            nm.notify(UPDATE_NOTIFICATION_ID, notif)
        } catch (_: Exception) {
        }
    }

    private fun postReadyNotification(versionName: String) {
        if (!canPostNotifications()) return
        try {
            val nm = ensureUpdateNotificationChannel() ?: return
            val launchIntent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
            }
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val contentPi = launchIntent?.let {
                PendingIntent.getActivity(appContext, 9102, it, piFlags)
            }

            val notif = NotificationCompat.Builder(appContext, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vanie_notification)
                .setContentTitle("VANIE v${versionName.ifBlank { "Update" }} Ready")
                .setContentText("Verified APK downloaded. Tap to install and replace.")
                .setAutoCancel(true)
                .apply { if (contentPi != null) setContentIntent(contentPi) }
                .build()
            nm.notify(UPDATE_NOTIFICATION_ID, notif)
        } catch (_: Exception) {
        }
    }

    private fun cancelProgressNotification() {
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(UPDATE_NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }

    private fun getUpdatesDirectory(): File {
        val base = appContext.getExternalFilesDir(null) ?: appContext.cacheDir
        val dir = File(base, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun stagedApkFile(): File = File(getUpdatesDirectory(), APK_FILE_NAME)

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
        remoteVersionName: String = lastUiState?.remoteVersionName ?: "",
        remoteVersionCode: Long = lastUiState?.remoteVersionCode ?: 0L,
        downloadedBytes: Long = 0L,
        totalBytes: Long = lastUiState?.totalBytes ?: -1L,
        updateAvailable: Boolean = false,
        readyToInstall: Boolean = pendingApkPath?.let { File(it).exists() } ?: false,
        installedCommitShort: String = lastUiState?.installedCommitShort ?: "",
        remoteCommitShort: String = lastUiState?.remoteCommitShort ?: "",
        remoteBlobShaShort: String = lastUiState?.remoteBlobShaShort ?: "",
        releaseNotes: String = lastUiState?.releaseNotes ?: "",
        updatedAtLabel: String = lastUiState?.updatedAtLabel ?: "",
        downloadSpeedBytesPerSec: Long = 0L,
        etaSeconds: Long = -1L,
        justUpdatedToBanner: String = prefs.getString(KEY_JUST_UPDATED_BANNER, "").orEmpty(),
        signatureMismatch: Boolean = false
    ): UpdateUiState {
        val cleanMsg = sanitizeUserMessage(message)
        val clampedProgress = progress.coerceIn(0, 100)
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
            readyToInstall = readyToInstall,
            installedCommitShort = installedCommitShort,
            remoteCommitShort = remoteCommitShort,
            remoteBlobShaShort = remoteBlobShaShort,
            releaseNotes = releaseNotes,
            updatedAtLabel = updatedAtLabel,
            downloadSpeedBytesPerSec = downloadSpeedBytesPerSec,
            etaSeconds = etaSeconds,
            autoDownloadOnWifi = isAutoDownloadOnWifiEnabled(),
            justUpdatedToBanner = justUpdatedToBanner,
            signatureMismatch = signatureMismatch
        )
        val json = gson.toJson(uiStateToMap(uiState))
        lastUiState = uiState
        lastSnapshotJson = json
        mainHandler.post {
            onStateChanged?.invoke(json)
            onUiStateChanged?.invoke(uiState)
        }
        return uiState
    }

    private fun uiStateToMap(ui: UpdateUiState): Map<String, Any> {
        return mapOf(
            "status" to ui.status,
            "progress" to ui.progress,
            "message" to ui.message,
            "currentVersionName" to ui.currentVersionName,
            "currentVersionCode" to ui.currentVersionCode,
            "remoteVersionName" to ui.remoteVersionName,
            "remoteVersionCode" to ui.remoteVersionCode,
            "downloadedBytes" to ui.downloadedBytes,
            "totalBytes" to ui.totalBytes,
            "updateAvailable" to ui.updateAvailable,
            "readyToInstall" to ui.readyToInstall,
            "installedCommitShort" to ui.installedCommitShort,
            "remoteCommitShort" to ui.remoteCommitShort,
            "remoteBlobShaShort" to ui.remoteBlobShaShort,
            "releaseNotes" to ui.releaseNotes,
            "updatedAtLabel" to ui.updatedAtLabel,
            "downloadSpeedBytesPerSec" to ui.downloadSpeedBytesPerSec,
            "etaSeconds" to ui.etaSeconds,
            "autoDownloadOnWifi" to ui.autoDownloadOnWifi,
            "justUpdatedToBanner" to ui.justUpdatedToBanner,
            "signatureMismatch" to ui.signatureMismatch
        )
    }

    companion object {
        const val EXTRA_OPEN_UPDATE_DIALOG = "com.vanie.ai.extra.OPEN_UPDATE_DIALOG"

        private const val ACTION_INSTALL_STATUS = "com.vanie.ai.ACTION_UPDATE_INSTALL_STATUS"
        private const val UPDATE_CHANNEL_ID = "vanie_updates"
        private const val UPDATE_NOTIFICATION_ID = 4401

        private const val REPO_OWNER = "AyushHarinkhede"
        private const val REPO_NAME = "VANIE"
        private const val APK_REPO_PATH = "app/build/outputs/apk/debug/app-debug.apk"
        private const val APK_ROOT_FALLBACK = "VANIE.apk"
        private const val GRADLE_FILE_PATH = "app/build.gradle.kts"
        private const val APK_FILE_NAME = "VANIE-update.apk"
        private const val TEMP_PART_NAME = "VANIE-update.apk.part"
        private const val TEMP_META_NAME = "VANIE-update.apk.meta"
        private const val MIN_APK_BYTES = 1_000_000L

        private const val PREFS_NAME = "vanie_updater_prefs"
        private const val KEY_AUTO_DOWNLOAD_WIFI = "auto_download_wifi"
        private const val KEY_LAST_CHECKED_MS = "last_checked_ms"
        private const val KEY_CACHED_INSTALLED_MTIME = "cached_installed_mtime"
        private const val KEY_CACHED_INSTALLED_LEN = "cached_installed_len"
        private const val KEY_CACHED_INSTALLED_BLOB_SHA = "cached_installed_blob_sha"
        private const val KEY_RECEIPT_UPDATE_TIME = "receipt_update_time"
        private const val KEY_RECEIPT_COMMIT_SHA = "receipt_commit_sha"
        private const val KEY_RECEIPT_BLOB_SHA = "receipt_blob_sha"
        private const val KEY_RECEIPT_VERSION_NAME = "receipt_version_name"
        private const val KEY_RECEIPT_VERSION_CODE = "receipt_version_code"
        private const val KEY_PENDING_INSTALL_PREV_TIME = "pending_install_prev_time"
        private const val KEY_PENDING_INSTALL_COMMIT_SHA = "pending_install_commit_sha"
        private const val KEY_PENDING_INSTALL_BLOB_SHA = "pending_install_blob_sha"
        private const val KEY_PENDING_INSTALL_VER_NAME = "pending_install_ver_name"
        private const val KEY_PENDING_INSTALL_VER_CODE = "pending_install_ver_code"
        private const val KEY_JUST_UPDATED_BANNER = "just_updated_banner"
        private const val KEY_STAGED_COMMIT_SHA = "staged_commit_sha"
        private const val KEY_STAGED_BLOB_SHA = "staged_blob_sha"
        private const val KEY_STAGED_VERSION_NAME = "staged_version_name"
        private const val KEY_STAGED_VERSION_CODE = "staged_version_code"
        private const val KEY_STAGED_NOTES = "staged_notes"
        private const val KEY_STAGED_UPDATED_AT = "staged_updated_at"
        private const val KEY_STAGED_COMPUTED_LEN = "staged_computed_len"
        private const val KEY_STAGED_COMPUTED_MTIME = "staged_computed_mtime"
        private const val KEY_STAGED_COMPUTED_BLOB_SHA = "staged_computed_blob_sha"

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

        fun compareVersionNames(left: String, right: String): Int {
            val a = Regex("(\\d+)").findAll(left).map { it.value.toIntOrNull() ?: 0 }.toList()
            val b = Regex("(\\d+)").findAll(right).map { it.value.toIntOrNull() ?: 0 }.toList()
            val max = maxOf(a.size, b.size)
            for (i in 0 until max) {
                val ai = a.getOrElse(i) { 0 }
                val bi = b.getOrElse(i) { 0 }
                if (ai != bi) return ai.compareTo(bi)
            }
            return left.trim().removePrefix("v").compareTo(right.trim().removePrefix("v"), ignoreCase = true)
        }

        fun parseApkCommitsAtomFeed(atomXml: String): RemoteApkCommitInfo? {
            if (atomXml.isBlank()) return null
            val entryMatch = Regex("(?s)<entry>(.*?)</entry>").find(atomXml) ?: return null
            val entry = entryMatch.groupValues[1]
            val sha = Regex("Commit/([0-9a-fA-F]{7,40})").find(entry)?.groupValues?.getOrNull(1)
                ?: Regex("/commit/([0-9a-fA-F]{7,40})").find(entry)?.groupValues?.getOrNull(1)
                ?: return null
            val updated = Regex("(?s)<updated>(.*?)</updated>").find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val rawPre = Regex("(?s)<content[^>]*>.*?<pre[^>]*>(.*?)</pre>.*?</content>").find(entry)
                ?.groupValues?.getOrNull(1)
                ?: Regex("(?s)<title[^>]*>(.*?)</title>").find(entry)?.groupValues?.getOrNull(1)
                ?: ""
            val decoded = rawPre
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return RemoteApkCommitInfo(
                commitSha = sha.lowercase(Locale.US),
                commitTitle = decoded,
                commitDateIso = updated
            )
        }

        fun isNewerRemoteBuild(
            curCode: Long,
            curName: String,
            installedBytes: Long,
            remoteCode: Long,
            remoteName: String,
            remoteBytes: Long,
            installedBlobSha: String = "",
            remoteBlobSha: String = "",
            recordedCommitSha: String = "",
            remoteCommitSha: String = ""
        ): Boolean {
            if (remoteCode > curCode) return true
            if (remoteCode in 1L until curCode) return false
            if (remoteName.isNotBlank() && curName.isNotBlank()) {
                val cmp = compareVersionNames(remoteName, curName)
                if (cmp > 0) return true
                if (cmp < 0) return false
            }
            if (remoteBlobSha.isNotBlank() && installedBlobSha.isNotBlank()) {
                return !remoteBlobSha.equals(installedBlobSha, ignoreCase = true)
            }
            if (remoteCommitSha.isNotBlank() && recordedCommitSha.isNotBlank()) {
                if (!remoteCommitSha.equals(recordedCommitSha, ignoreCase = true)) return true
                if (remoteBytes > MIN_APK_BYTES && installedBytes > 0L && remoteBytes == installedBytes) return false
            }
            if (remoteBytes > MIN_APK_BYTES && installedBytes > 0L && remoteBytes != installedBytes) return true
            return false
        }

        fun computeGitBlobSha1(file: File): String? {
            if (!file.exists() || !file.isFile) return null
            return try {
                val md = MessageDigest.getInstance("SHA-1")
                md.update("blob ${file.length()}\u0000".toByteArray(Charsets.UTF_8))
                FileInputStream(file).use { fis ->
                    val buf = ByteArray(65_536)
                    var r: Int
                    while (fis.read(buf).also { r = it } != -1) {
                        md.update(buf, 0, r)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                null
            }
        }

        fun sanitizeChangelogText(raw: String?): String {
            val line = raw.orEmpty()
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
            if (line.isBlank()) return ""
            if (line.contains("http://", ignoreCase = true) || line.contains("https://", ignoreCase = true)) {
                return line.replace(Regex("https?://\\S+"), "").trim()
            }
            return if (line.length > 140) line.take(137) + "..." else line
        }

        fun formatCommitDateLabel(isoDate: String): String {
            if (isoDate.isBlank()) return ""
            return try {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed: Date = parser.parse(isoDate.trim()) ?: return ""
                SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(parsed)
            } catch (_: Exception) {
                ""
            }
        }

        fun formatTransferProgressLabel(
            downloadedBytes: Long,
            totalBytes: Long,
            bytesPerSec: Long,
            etaSeconds: Long
        ): String {
            val dlMb = downloadedBytes / (1024f * 1024f)
            val base = if (totalBytes > 0L) {
                val totMb = totalBytes / (1024f * 1024f)
                val pct = ((downloadedBytes * 100.0) / totalBytes).roundToInt().coerceIn(0, 100)
                String.format(Locale.US, "Downloading %d%% (%.1f / %.1f MB)", pct, dlMb, totMb)
            } else {
                String.format(Locale.US, "Downloading %.1f MB", dlMb)
            }
            val speedPart = if (bytesPerSec > 0L) {
                val mbps = bytesPerSec / (1024f * 1024f)
                if (mbps >= 0.1f) String.format(Locale.US, " • %.1f MB/s", mbps)
                else String.format(Locale.US, " • %d KB/s", (bytesPerSec / 1024L).coerceAtLeast(1L))
            } else ""
            val etaPart = when {
                etaSeconds >= 60L -> " • ~${etaSeconds / 60L}m ${etaSeconds % 60L}s left"
                etaSeconds > 0L -> " • ~${etaSeconds}s left"
                else -> ""
            }
            return base + speedPart + etaPart
        }

        fun buildPartMetaSignature(commitSha: String, blobSha: String, totalBytes: Long): String {
            val key = blobSha.ifBlank { commitSha }
            return if (key.isBlank() && totalBytes <= 0L) "" else "$key|$totalBytes"
        }

        fun sanitizeUserMessage(raw: String?): String {
            val text = raw?.trim().orEmpty()
            if (text.isBlank()) return "Update check failed. Check your connection and try again."
            val lower = text.lowercase(Locale.US)
            if (lower.contains("github") && lower.contains("http") ||
                lower.contains("http://") || lower.contains("https://") ||
                lower.contains("app/build") || (lower.contains(".apk") && lower.contains("/"))
            ) {
                return "Unable to complete update download right now. Please try again."
            }
            if (lower.contains("unknownhost") ||
                lower.contains("timeout") ||
                lower.contains("failed to connect") ||
                lower.contains("connection reset") ||
                lower.contains("connection refused") ||
                lower.contains("network is unreachable") ||
                lower.contains("no route to host") ||
                lower.contains("unable to resolve host")
            ) {
                return "Internet connection unavailable. Please connect and retry."
            }
            return text
        }

        private fun isImmutableShaUrl(urlStr: String): Boolean {
            return Regex("/[0-9a-fA-F]{40}/").containsMatchIn(urlStr)
        }

        private fun appendCacheBuster(urlStr: String): String {
            return appendStableCacheBuster(urlStr, System.currentTimeMillis())
        }

        private fun appendStableCacheBuster(urlStr: String, nonce: Long): String {
            val sep = if (urlStr.contains("?")) "&" else "?"
            return "${urlStr}${sep}_t=$nonce"
        }
    }
}
