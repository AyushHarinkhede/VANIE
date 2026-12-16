package com.vanie.ai.notification

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.util.Log
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.util.VanieTtsUtils
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

data class IncomingNotificationMessage(
    val key: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val text: String,
    val timestampMs: Long,
    val canReply: Boolean,
    val replied: Boolean = false
)

internal data class ReplyableNotificationHandle(
    val message: IncomingNotificationMessage,
    val actionIntent: PendingIntent,
    val remoteInputs: Array<RemoteInput>
)

class VanieNotificationService : NotificationListenerService(), TextToSpeech.OnInitListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false

    override fun onCreate() {
        super.onCreate()
        try {
            tts = TextToSpeech(this, this)
        } catch (e: Exception) {
            Log.e(TAG, "TTS init failed: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale.US)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.getDefault())
            }
            isTtsReady = true
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        Log.d(TAG, "Notification Listener Connected!")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bodyText = extractMessageText(extras)
        if (sender.isBlank() || bodyText.isBlank()) return

        // Ignore self-echoed notifications ("You: ...")
        if (sender.equals("You", ignoreCase = true) || bodyText.startsWith("You:", ignoreCase = true)) return

        val replyAction = findReplyAction(notification)
        val appLabel = resolveFriendlyAppName(pkg)
        val entry = IncomingNotificationMessage(
            key = sbn.key ?: "$pkg:$sender",
            packageName = pkg,
            appName = appLabel,
            sender = sender,
            text = bodyText,
            timestampMs = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
            canReply = replyAction != null
        )

        recentMessages[entry.key] = entry
        trimRecentMessages()

        if (replyAction != null) {
            val inputs = replyAction.remoteInputs
            val actionIntent = replyAction.actionIntent
            if (inputs != null && inputs.isNotEmpty() && actionIntent != null) {
                replyHandles[entry.key] = ReplyableNotificationHandle(entry, actionIntent, inputs)
            }
        }

        val automationCfg = VanieAutomationConfig(applicationContext)
        val settings = automationCfg.load()

        if (settings.autoReadMessages && isTtsReady && !isDeviceQuietMode(applicationContext)) {
            val sig = "${entry.key}|${entry.text}"
            if (sig != lastSpokenNotificationSig) {
                lastSpokenNotificationSig = sig
                VanieTtsUtils.speakExpressive(
                    tts,
                    "New $appLabel message from $sender: $bodyText",
                    "VANIE_NOTIF_READ"
                )
            }
        }

        if (settings.autoReplyMessages && replyAction != null && isMessagingApp(pkg)) {
            val dedupeKey = "$pkg|${sender.lowercase(Locale.US)}"
            val now = System.currentTimeMillis()
            val lastReplyAt = autoReplyCooldowns[dedupeKey] ?: 0L
            // Prevent reply loops or spamming the same sender within 25 seconds
            if (now - lastReplyAt < 25_000L) return
            if (now - entry.timestampMs > 45_000L) return

            autoReplyCooldowns[dedupeKey] = now
            val handle = replyHandles[entry.key] ?: return

            serviceScope.launch {
                val replyText = generateAutoReplyText(
                    context = applicationContext,
                    sender = sender,
                    incomingText = bodyText,
                    appName = appLabel,
                    useOnlineAi = settings.autoReplyUseOnlineAi
                )
                val ok = dispatchRemoteInputReply(applicationContext, handle, replyText)
                if (ok) {
                    recentMessages[entry.key] = entry.copy(replied = true)
                    automationCfg.recordEvent(
                        category = "auto_reply",
                        summary = "Replied to $sender ($appLabel): $replyText"
                    )
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        serviceScope.cancel()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VanieNotificationService"
        @Volatile
        private var instance: VanieNotificationService? = null
        @Volatile
        private var lastSpokenNotificationSig: String? = null

        private val recentMessages = ConcurrentHashMap<String, IncomingNotificationMessage>()
        private val replyHandles = ConcurrentHashMap<String, ReplyableNotificationHandle>()
        private val autoReplyCooldowns = ConcurrentHashMap<String, Long>()

        fun isConnected(): Boolean = instance != null

        fun isDeviceQuietMode(context: Context): Boolean {
            return try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val ringerQuiet = am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL
                val dndActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm != null) {
                    nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                } else false
                ringerQuiet || dndActive
            } catch (_: Exception) {
                false
            }
        }

        fun getRecentMessagesSnapshot(limit: Int = 8): List<IncomingNotificationMessage> {
            return recentMessages.values
                .sortedByDescending { it.timestampMs }
                .take(limit)
        }

        fun getMessageSendersSummary(): String {
            if (instance == null && recentMessages.isEmpty()) {
                return "Notification listener is not enabled. Enable it in Settings so VANIE can track incoming messages."
            }
            val latest = getRecentMessagesSnapshot(8)
            if (latest.isNotEmpty()) {
                val uniqueSenders = latest.distinctBy { "${it.sender.lowercase(Locale.US)}|${it.appName}" }.take(5)
                val desc = uniqueSenders.joinToString(", ") { "${it.sender} (${it.appName})" }
                return if (uniqueSenders.size == 1) {
                    "Latest message is from ${uniqueSenders[0].sender} on ${uniqueSenders[0].appName}."
                } else {
                    "Recent messages from ${uniqueSenders.size} senders: $desc."
                }
            }
            val active = try {
                instance?.activeNotifications?.filter { sbn ->
                    sbn.packageName != instance?.packageName &&
                        (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) == 0
                }.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            if (active.isEmpty()) {
                return "No unread messages right now."
            }
            val names = active.mapNotNull { sbn ->
                val title = sbn.notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                val app = resolveFriendlyAppName(sbn.packageName)
                if (!title.isNullOrBlank()) "$title ($app)" else null
            }.distinct().take(5)
            return if (names.isEmpty()) {
                "You have ${active.size} active notification(s)."
            } else {
                "Unread notifications from: ${names.joinToString(", ")}."
            }
        }

        fun readMessageForQuery(senderOrAppQuery: String?): String {
            val cleanQuery = senderOrAppQuery?.trim()?.lowercase(Locale.US).orEmpty()
            if (cleanQuery.isBlank() || cleanQuery in setOf("latest", "last", "all", "recent")) {
                return getUnreadNotificationsSummary()
            }
            val matches = getRecentMessagesSnapshot(12).filter {
                it.sender.lowercase(Locale.US).contains(cleanQuery) ||
                    it.appName.lowercase(Locale.US).contains(cleanQuery)
            }
            if (matches.isEmpty()) {
                return "No recent message found from '$senderOrAppQuery'."
            }
            val lines = matches.take(3).map { "• **${it.sender}** (${it.appName}): ${it.text}" }
            return "**Messages matching '$senderOrAppQuery':**\n${lines.joinToString("\n")}"
        }

        fun dismissNotifications(senderOrAppQuery: String?): String {
            val service = instance ?: return "Notification listener is not enabled."
            val cleanQuery = senderOrAppQuery?.trim()?.lowercase(Locale.US).orEmpty()
            return try {
                if (cleanQuery.isBlank() || cleanQuery in setOf("all", "sab", "everything")) {
                    service.cancelAllNotifications()
                    recentMessages.clear()
                    replyHandles.clear()
                    "Cleared all dismissible notifications."
                } else {
                    val toDismiss = recentMessages.values.filter {
                        it.sender.lowercase(Locale.US).contains(cleanQuery) ||
                            it.appName.lowercase(Locale.US).contains(cleanQuery)
                    }
                    if (toDismiss.isEmpty()) {
                        "No notification matched '$senderOrAppQuery'."
                    } else {
                        toDismiss.forEach { msg ->
                            runCatching { service.cancelNotification(msg.key) }
                            recentMessages.remove(msg.key)
                            replyHandles.remove(msg.key)
                        }
                        "Dismissed ${toDismiss.size} notification(s) for '$senderOrAppQuery'."
                    }
                }
            } catch (e: Exception) {
                "Could not dismiss notifications: ${e.message}"
            }
        }

        fun replyToNotification(senderOrAppQuery: String?, replyText: String): Pair<Boolean, String> {
            if (replyText.isBlank()) {
                return false to "Please specify the reply text."
            }
            val service = instance ?: return false to "Notification Listener is not enabled. Enable it in Settings to reply directly."

            val cleanQuery = senderOrAppQuery?.trim()?.lowercase(Locale.US).orEmpty()
            val candidates = replyHandles.values.sortedByDescending { it.message.timestampMs }
            val match = if (cleanQuery.isBlank() || cleanQuery == "latest" || cleanQuery == "last") {
                candidates.firstOrNull()
            } else {
                candidates.firstOrNull {
                    it.message.sender.lowercase(Locale.US).contains(cleanQuery) ||
                        it.message.appName.lowercase(Locale.US).contains(cleanQuery)
                }
            } ?: return false to if (cleanQuery.isBlank()) {
                "No replyable incoming message notification is available right now."
            } else {
                "No active replyable notification found for '$senderOrAppQuery'."
            }

            val sent = dispatchRemoteInputReply(service.applicationContext, match, replyText.trim())
            return if (sent) {
                recentMessages[match.message.key] = match.message.copy(replied = true)
                VanieAutomationConfig(service.applicationContext).recordEvent(
                    category = "manual_reply",
                    summary = "Replied to ${match.message.sender} (${match.message.appName}): ${replyText.trim()}"
                )
                true to "Replied to ${match.message.sender} on ${match.message.appName}: \"${replyText.trim()}\""
            } else {
                false to "Could not dispatch inline reply to ${match.message.sender}."
            }
        }

        fun getUnreadNotificationsSummary(): String {
            val service = instance ?: return "Notification listener permission is not enabled."
            val cached = getRecentMessagesSnapshot(6)
            if (cached.isNotEmpty()) {
                val lines = cached.map { msg ->
                    val replyTag = if (msg.replied) " (Replied)" else if (msg.canReply) " (Reply ready)" else ""
                    "• **${msg.sender}** (${msg.appName})$replyTag: ${msg.text}"
                }
                return "**Recent Messages & Notifications:**\n${lines.joinToString("\n")}"
            }

            val notifications = try {
                service.activeNotifications
            } catch (_: Exception) {
                null
            }
            if (notifications.isNullOrEmpty()) {
                return "You have no unread notifications right now."
            }

            val summaryList = mutableListOf<String>()
            for (sbn in notifications.take(6)) {
                val extras = sbn.notification.extras ?: continue
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: "System"
                val text = extractMessageText(extras)
                val appName = resolveFriendlyAppName(sbn.packageName)
                if (text.isNotBlank()) {
                    summaryList.add("• **$title** ($appName): $text")
                }
            }

            return if (summaryList.isNotEmpty()) {
                "**Recent Notifications:**\n${summaryList.joinToString("\n")}"
            } else {
                "No unread notification text found."
            }
        }

        private fun dispatchRemoteInputReply(
            context: Context,
            handle: ReplyableNotificationHandle,
            replyText: String
        ): Boolean {
            return try {
                val bundle = Bundle()
                for (input in handle.remoteInputs) {
                    bundle.putCharSequence(input.resultKey, replyText)
                }
                val intent = Intent()
                RemoteInput.addResultsToIntent(handle.remoteInputs, intent, bundle)
                handle.actionIntent.send(context, 0, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "RemoteInput reply error: ${e.message}", e)
                false
            }
        }

        private fun generateAutoReplyText(
            context: Context,
            sender: String,
            incomingText: String,
            appName: String,
            useOnlineAi: Boolean
        ): String {
            if (useOnlineAi) {
                try {
                    val apiCfg = VanieApiConfig(context).load()
                    val client = VanieOnlineApiClient(context)
                    if (apiCfg.onlineAiEnabled && apiCfg.apiKey.isNotBlank() && client.isNetworkAvailable()) {
                        val prompt = "Write a concise, natural, polite auto-reply (1-2 short sentences, no emojis, match sender's English or Hinglish language) to this $appName message from $sender: \"$incomingText\""
                        val res = client.queryOnlineAi(query = prompt, settings = apiCfg)
                        if (res.success && res.reply.isNotBlank()) {
                            return res.reply.take(240)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            return buildOfflineSmartReply(incomingText)
        }

        fun buildOfflineSmartReply(incomingText: String): String {
            val lower = incomingText.lowercase(Locale.US)
            return when {
                Regex("\\b(where are you|kahan ho|kaha ho|kidhar ho)\\b").containsMatchIn(lower) ->
                    "I'm currently busy and will message you back shortly."
                Regex("\\b(call me|call karo|phone karo|urgent|emergency)\\b").containsMatchIn(lower) ->
                    "Got your message. I'll call you back as soon as I'm free."
                Regex("\\b(hi+|hello+|hey+|namaste)\\b").containsMatchIn(lower) ->
                    "Hi, I'm away from my phone right now and will get back to you soon."
                Regex("\\b(ok|okay|thik|theek|thanks|thank you)\\b").containsMatchIn(lower) ->
                    "Thanks, noted. Will catch up shortly."
                else ->
                    "I'm currently unavailable on hands-free mode. I've received your message and will reply shortly."
            }
        }

        private fun findReplyAction(notification: Notification): Notification.Action? {
            notification.actions?.forEach { action ->
                if (action.remoteInputs != null && action.remoteInputs.isNotEmpty() && action.actionIntent != null) {
                    return action
                }
            }
            try {
                val wearableExtender = Notification.WearableExtender(notification)
                wearableExtender.actions.forEach { action ->
                    if (action.remoteInputs != null && action.remoteInputs.isNotEmpty() && action.actionIntent != null) {
                        return action
                    }
                }
            } catch (_: Exception) {
            }
            return null
        }

        private fun extractMessageText(extras: Bundle): String {
            val direct = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            if (!direct.isNullOrBlank()) return direct
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            if (!bigText.isNullOrBlank()) return bigText
            return ""
        }

        private fun isMessagingApp(pkg: String): Boolean {
            return pkg in setOf(
                "com.whatsapp",
                "com.whatsapp.w4b",
                "org.telegram.messenger",
                "com.instagram.android",
                "com.facebook.orca",
                "com.google.android.apps.messaging",
                "com.android.mms",
                "com.samsung.android.messaging"
            )
        }

        private fun resolveFriendlyAppName(pkg: String): String {
            return when (pkg) {
                "com.whatsapp" -> "WhatsApp"
                "com.whatsapp.w4b" -> "WhatsApp Business"
                "org.telegram.messenger" -> "Telegram"
                "com.instagram.android" -> "Instagram"
                "com.facebook.orca" -> "Messenger"
                "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" -> "Messages"
                else -> pkg.substringAfterLast(".").replaceFirstChar { it.uppercase() }
            }
        }

        private fun trimRecentMessages() {
            if (recentMessages.size <= 30) return
            val oldest = recentMessages.values.sortedBy { it.timestampMs }.take(recentMessages.size - 30)
            oldest.forEach {
                recentMessages.remove(it.key)
                replyHandles.remove(it.key)
            }
        }
    }
}
