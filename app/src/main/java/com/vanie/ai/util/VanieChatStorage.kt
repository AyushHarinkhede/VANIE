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
import com.google.gson.reflect.TypeToken
import com.vanie.ai.ui.screens.ChatMessage
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.min

data class VanieUserProfile(
    val name: String = "Friend",
    val city: String = "",
    val bio: String = "",
    val avatarPath: String = "",
    val ttsEnabled: Boolean = false,
    val speechRate: Float = 1.0f,
    val typingAnimationEnabled: Boolean = true,
    val conciseMode: Boolean = false,
    val autoListenAfterReply: Boolean = false
)

object VanieChatStorage {
    private const val PREFS_NAME = "vanie_chat_state_v2"
    private const val KEY_MESSAGES = "chat_messages_json"
    private const val KEY_PROFILE = "user_profile_json"
    private val gson = Gson()

    fun loadProfile(context: Context): VanieUserProfile {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PROFILE, null) ?: return VanieUserProfile()
            gson.fromJson(raw, VanieUserProfile::class.java) ?: VanieUserProfile()
        } catch (_: Exception) {
            VanieUserProfile()
        }
    }

    fun saveProfile(context: Context, profile: VanieUserProfile) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_PROFILE, gson.toJson(profile)).apply()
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
            val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
            val type = object : TypeToken<List<ChatMessage>>() {}.type
            val parsed: List<ChatMessage>? = gson.fromJson(raw, type)
            parsed?.map { it.copy(animateTyping = false) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMessages(context: Context, messages: List<ChatMessage>) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val trimmed = messages.takeLast(120).map { it.copy(animateTyping = false) }
            prefs.edit().putString(KEY_MESSAGES, gson.toJson(trimmed)).apply()
        } catch (_: Exception) {
        }
    }

    fun clearMessages(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_MESSAGES).apply()
        } catch (_: Exception) {
        }
    }

    fun timeGreeting(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String {
        return when (hourOfDay) {
            in 5..11 -> "Good morning,"
            in 12..16 -> "Good afternoon,"
            in 17..21 -> "Good evening,"
            else -> "Good night,"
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
