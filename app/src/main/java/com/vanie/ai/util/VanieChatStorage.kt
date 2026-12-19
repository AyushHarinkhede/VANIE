package com.vanie.ai.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.vanie.ai.ui.screens.ChatMessage
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.min

data class VanieUserProfile(
    val name: String = "Friend",
    val age: Int? = null,
    val city: String = "",
    val bio: String = "",
    val avatarPath: String = "",
    val email: String = "",
    val googleSub: String = "",
    val isGoogleLinked: Boolean = false,
    val cloudFileId: String = "",
    val lastCloudSyncMs: Long = 0L,
    val ttsEnabled: Boolean = false,
    val speechRate: Float = 1.0f,
    val typingAnimationEnabled: Boolean = true,
    val conciseMode: Boolean = false,
    val autoListenAfterReply: Boolean = true,
    val floatingBubbleEnabled: Boolean = true
)

data class VanieChatSession(
    val id: String,
    val title: String,
    val updatedAtMs: Long,
    val messages: List<ChatMessage>
)

object VanieChatStorage {
    private const val PREFS_NAME = "vanie_chat_state_v2"
    private const val KEY_MESSAGES = "chat_messages_json"
    private const val KEY_CHAT_SESSIONS = "chat_sessions_json"
    private const val KEY_ACTIVE_SESSION_ID = "active_chat_session_id"
    private const val KEY_PROFILE = "user_profile_json"
    private const val MAX_CHAT_HISTORY_SESSIONS = 50
    private const val MAX_MESSAGES_PER_SESSION = 120
    private val gson = Gson()

    fun loadProfile(context: Context): VanieUserProfile {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PROFILE, null) ?: return VanieUserProfile()
            parseProfileJsonSafe(raw)
        } catch (_: Exception) {
            VanieUserProfile()
        }
    }

    /**
     * Parses profile JSON defensively via JsonObject so schema additions never leave
     * Kotlin non-null String fields null when upgrading from older local storage.
     */
    fun parseProfileJsonSafe(rawJson: String): VanieUserProfile {
        return try {
            val obj = JsonParser.parseString(rawJson).asJsonObject
            fun str(key: String, def: String = ""): String =
                obj.get(key)?.takeIf { !it.isJsonNull }?.asString ?: def

            fun bool(key: String, def: Boolean): Boolean =
                obj.get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: def

            fun flt(key: String, def: Float): Float =
                obj.get(key)?.takeIf { !it.isJsonNull }?.asFloat ?: def

            fun lng(key: String, def: Long): Long =
                obj.get(key)?.takeIf { !it.isJsonNull }?.asLong ?: def

            val ageVal = obj.get("age")?.takeIf { !it.isJsonNull }?.asInt?.takeIf { it in 1..130 }
            val hasContinuousV2 = obj.get("continuousVoiceV2")?.takeIf { !it.isJsonNull }?.asBoolean == true
            val resolvedAutoListen = if (hasContinuousV2) bool("autoListenAfterReply", true) else true

            VanieUserProfile(
                name = str("name", "Friend").ifBlank { "Friend" },
                age = ageVal,
                city = str("city"),
                bio = str("bio"),
                avatarPath = str("avatarPath"),
                email = str("email"),
                googleSub = str("googleSub"),
                isGoogleLinked = bool("isGoogleLinked", false),
                cloudFileId = str("cloudFileId"),
                lastCloudSyncMs = lng("lastCloudSyncMs", 0L),
                ttsEnabled = bool("ttsEnabled", false),
                speechRate = flt("speechRate", 1.0f).coerceIn(0.75f, 1.35f),
                typingAnimationEnabled = true,
                conciseMode = bool("conciseMode", false),
                autoListenAfterReply = resolvedAutoListen,
                floatingBubbleEnabled = bool("floatingBubbleEnabled", true)
            )
        } catch (_: Exception) {
            VanieUserProfile()
        }
    }

    fun saveProfile(context: Context, profile: VanieUserProfile) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val normalizedProfile = profile.copy(typingAnimationEnabled = true)
            val jsonObj = JsonParser.parseString(gson.toJson(normalizedProfile)).asJsonObject
            jsonObj.addProperty("continuousVoiceV2", true)
            prefs.edit().putString(KEY_PROFILE, jsonObj.toString()).apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Decodes a gallery image Uri, center-crops & scales it to at most 512x512,
     * saves it into private app storage, and deletes older avatar files.
     */
    fun saveProfileAvatarFromUri(context: Context, sourceUri: Uri): String? {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1024 || bounds.outHeight / sampleSize > 1024) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            saveCroppedAvatarBitmap(context, decoded)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Downloads an HTTP/HTTPS avatar photo (e.g. from Google People API) and persists it locally.
     */
    fun saveProfileAvatarFromUrl(context: Context, imageUrl: String): String? {
        if (!imageUrl.startsWith("http", ignoreCase = true)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            saveCroppedAvatarBitmap(context, decoded)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveCroppedAvatarBitmap(context: Context, decoded: Bitmap): String? {
        return try {
            val side = min(decoded.width, decoded.height)
            val cropX = ((decoded.width - side) / 2).coerceAtLeast(0)
            val cropY = ((decoded.height - side) / 2).coerceAtLeast(0)
            val squared = Bitmap.createBitmap(decoded, cropX, cropY, side, side)
            if (squared !== decoded) decoded.recycle()

            val targetSize = min(512, side)
            val finalBitmap = if (side != targetSize) {
                Bitmap.createScaledBitmap(squared, targetSize, targetSize, true).also {
                    squared.recycle()
                }
            } else {
                squared
            }

            val profileDir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
            profileDir.listFiles()?.forEach { oldFile ->
                if (oldFile.isFile) oldFile.delete()
            }
            val outFile = File(profileDir, "avatar_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.flush()
            }
            finalBitmap.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun deleteProfileAvatar(context: Context, path: String) {
        try {
            if (path.isNotBlank()) {
                File(path).takeIf { it.exists() }?.delete()
            }
            File(context.filesDir, "profile_avatars").listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    fun loadMessages(context: Context): List<ChatMessage> {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ensureActiveSessionId(context)
            val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
            val type = object : TypeToken<List<ChatMessage>>() {}.type
            val parsed: List<ChatMessage>? = gson.fromJson(raw, type)
            val normalized = normalizeMessages(parsed.orEmpty())
            if (normalized != parsed) {
                prefs.edit().putString(KEY_MESSAGES, gson.toJson(normalized)).apply()
            }
            normalized
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMessages(context: Context, messages: List<ChatMessage>) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ensureActiveSessionId(context)
            val trimmed = normalizeMessages(messages).takeLast(MAX_MESSAGES_PER_SESSION)
            prefs.edit().putString(KEY_MESSAGES, gson.toJson(trimmed)).apply()
        } catch (_: Exception) {
        }
    }

    fun loadChatSessions(context: Context): List<VanieChatSession> {
        return readChatSessions(context).sortedByDescending { it.updatedAtMs }
    }

    fun startNewSession(context: Context, currentMessages: List<ChatMessage>) {
        archiveActiveSession(context, currentMessages)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ACTIVE_SESSION_ID, UUID.randomUUID().toString())
            .putString(KEY_MESSAGES, gson.toJson(emptyList<ChatMessage>()))
            .apply()
    }

    fun openChatSession(
        context: Context,
        sessionId: String,
        currentMessages: List<ChatMessage>
    ): List<ChatMessage>? {
        val sessions = readChatSessions(context)
        val selected = sessions.firstOrNull { it.id == sessionId } ?: return null
        archiveActiveSession(context, currentMessages)
        val normalized = normalizeMessages(selected.messages).takeLast(MAX_MESSAGES_PER_SESSION)
        val remainingSessions = readChatSessions(context)
            .filterNot { it.id == selected.id }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CHAT_SESSIONS, gson.toJson(remainingSessions))
            .putString(KEY_ACTIVE_SESSION_ID, selected.id)
            .putString(KEY_MESSAGES, gson.toJson(normalized))
            .apply()
        return normalized
    }

    fun clearCurrentSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeId = ensureActiveSessionId(context)
        val remainingSessions = readChatSessions(context).filterNot { it.id == activeId }
        prefs.edit()
            .putString(KEY_CHAT_SESSIONS, gson.toJson(remainingSessions))
            .putString(KEY_ACTIVE_SESSION_ID, UUID.randomUUID().toString())
            .putString(KEY_MESSAGES, gson.toJson(emptyList<ChatMessage>()))
            .apply()
    }

    fun clearMessages(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_MESSAGES).apply()
        } catch (_: Exception) {
        }
    }

    fun buildChatSessionTitle(messages: List<ChatMessage>): String {
        val firstUserMessage = messages.firstOrNull { it.sender == "user" }?.text
        val title = firstUserMessage.orEmpty().trim().replace(Regex("\\s+"), " ")
        if (title.isBlank()) return "New chat"
        return if (title.length > 48) "${title.take(45).trimEnd()}..." else title
    }

    private fun archiveActiveSession(context: Context, messages: List<ChatMessage>) {
        if (messages.isEmpty()) return
        val normalized = normalizeMessages(messages).takeLast(MAX_MESSAGES_PER_SESSION)
        val id = ensureActiveSessionId(context)
        val archived = VanieChatSession(
            id = id,
            title = buildChatSessionTitle(normalized),
            updatedAtMs = System.currentTimeMillis(),
            messages = normalized
        )
        val updatedSessions = (readChatSessions(context).filterNot { it.id == id } + archived)
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_CHAT_HISTORY_SESSIONS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHAT_SESSIONS, gson.toJson(updatedSessions))
            .apply()
    }

    private fun readChatSessions(context: Context): List<VanieChatSession> {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CHAT_SESSIONS, null) ?: return emptyList()
            val type = object : TypeToken<List<VanieChatSession>>() {}.type
            val parsed: List<VanieChatSession>? = gson.fromJson(raw, type)
            parsed.orEmpty()
                .filter { it.id.isNotBlank() && it.messages.isNotEmpty() }
                .map { session ->
                    session.copy(messages = normalizeMessages(session.messages))
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun ensureActiveSessionId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getString(KEY_ACTIVE_SESSION_ID, null)
            ?.takeIf { it.isNotBlank() }
        if (current != null) return current
        return UUID.randomUUID().toString().also { id ->
            prefs.edit().putString(KEY_ACTIVE_SESSION_ID, id).apply()
        }
    }

    private fun normalizeMessages(messages: List<ChatMessage>): List<ChatMessage> {
        return messages.map { message ->
            message.copy(
                timestampMs = message.timestampMs.takeIf { it > 0L }
                    ?: resolveLegacyTimestamp(message.timestamp),
                animateTyping = false
            )
        }
    }

    private fun resolveLegacyTimestamp(timestamp: String): Long {
        val parsedTime = listOf("HH:mm", "h:mm a")
            .firstNotNullOfOrNull { pattern ->
                try {
                    SimpleDateFormat(pattern, Locale.getDefault()).parse(timestamp)
                } catch (_: Exception) {
                    null
                }
            }
        val calendar = Calendar.getInstance()
        if (parsedTime != null) {
            val parsedCalendar = Calendar.getInstance().apply { time = parsedTime }
            calendar.set(Calendar.HOUR_OF_DAY, parsedCalendar.get(Calendar.HOUR_OF_DAY))
            calendar.set(Calendar.MINUTE, parsedCalendar.get(Calendar.MINUTE))
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    fun timeGreeting(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String {
        return when (hourOfDay) {
            in 5..11 -> "Good morning,"
            in 12..16 -> "Good afternoon,"
            in 17..21 -> "Good evening,"
            else -> "Good night,"
        }
    }

    fun extendedHeroGreeting(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Pair<String, String> {
        return when (hourOfDay) {
            in 5..11 -> "Good morning," to "Everything is lined up & ready for you,"
            in 12..16 -> "Good afternoon," to "Ready to take effortless command today,"
            in 17..21 -> "Good evening," to "All systems tuned in & standing by for you,"
            else -> "Good night," to "Quiet, hands-free control whenever you need,"
        }
    }

    fun buildExportTranscript(profile: VanieUserProfile, messages: List<ChatMessage>): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val userName = profile.name.trim().ifBlank { "User" }
        val sb = StringBuilder()
        sb.appendLine("VANIE — Chat Transcript")
        sb.appendLine("Exported: $stamp")
        sb.appendLine("User: $userName")
        sb.appendLine("----------------------------------------")
        sb.appendLine()
        for (msg in messages) {
            val speaker = if (msg.sender == "user") userName else "VANIE"
            sb.appendLine("[$speaker • ${msg.timestamp}]")
            sb.appendLine(msg.text)
            sb.appendLine()
        }
        return sb.toString()
    }

    /**
     * Saves transcript to Downloads (best-effort) and opens a clean Share Sheet so the user can save or share anywhere.
     */
    fun exportAndShareTranscript(
        context: Context,
        profile: VanieUserProfile,
        messages: List<ChatMessage>
    ): String {
        if (messages.isEmpty()) return "No chat messages to export yet."
        val transcript = buildExportTranscript(profile, messages)
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "VANIE_Chat_$fileStamp.txt"

        var savedToDownloads = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(transcript.toByteArray(Charsets.UTF_8))
                        savedToDownloads = true
                    }
                }
            }
        } catch (_: Exception) {
        }

        return try {
            val shareDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val tempFile = File(shareDir, fileName)
            tempFile.writeText(transcript, Charsets.UTF_8)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                tempFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "VANIE Chat Export")
                putExtra(Intent.EXTRA_TEXT, transcript)
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "Export VANIE Chat").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            if (savedToDownloads) "Saved to Downloads & opened share menu" else "Export ready"
        } catch (_: Exception) {
            if (savedToDownloads) "Chat saved to Downloads/$fileName" else "Could not export chat"
        }
    }
}
