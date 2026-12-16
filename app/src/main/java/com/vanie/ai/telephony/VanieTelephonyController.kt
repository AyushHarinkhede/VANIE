package com.vanie.ai.telephony

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telephony.SmsManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.receiver.CallPhase
import com.vanie.ai.receiver.VanieCallReceiver
import java.net.URLEncoder

data class ResolvedContact(
    val id: String,
    val name: String,
    val number: String
)

sealed class ContactResolutionResult {
    data class SingleMatch(val contact: ResolvedContact) : ContactResolutionResult()
    data class MultipleMatches(val query: String, val matches: List<ResolvedContact>) : ContactResolutionResult()
    object NoMatch : ContactResolutionResult()
}

data class PendingMessageDraft(
    val contactName: String,
    val number: String,
    val messageText: String,
    val isWhatsApp: Boolean
)

class VanieTelephonyController(private val context: Context) {

    var pendingDraft: PendingMessageDraft? = null
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, duration).show()
        } else {
            mainHandler.post { Toast.makeText(appContext, message, duration).show() }
        }
    }

    /**
     * Precision Smart Contact Resolver Engine:
     * 1. Exact Name Matching: "Ayush" matches exact contact "Ayush" over "Ayush Sharma" / "Ayush Gupta".
     * 2. Full Name Matching: "Ayush Gupta" matches specific "Ayush Gupta".
     * 3. Disambiguation: "Sharma" returns MultipleMatches if multiple contacts match.
     */
    fun resolveContactPrecision(query: String): ContactResolutionResult {
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isBlank() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return ContactResolutionResult.NoMatch
        }

        val contactsList = mutableListOf<ResolvedContact>()
        try {
            val contentResolver = appContext.contentResolver
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                null
            )

            cursor?.use {
                val idIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (it.moveToNext()) {
                    val id = if (idIndex != -1) it.getString(idIndex) else ""
                    val name = if (nameIndex != -1) it.getString(nameIndex) ?: "" else ""
                    val number = if (numberIndex != -1) it.getString(numberIndex) ?: "" else ""
                    if (name.isNotBlank() && number.isNotBlank()) {
                        if (contactsList.none { c -> c.name.equals(name, ignoreCase = true) && c.number == number }) {
                            contactsList.add(ResolvedContact(id, name, number))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (contactsList.isEmpty()) {
            return ContactResolutionResult.NoMatch
        }

        // Rule 1: Prioritize EXACT Name Match (e.g. "Ayush" vs "Ayush Sharma" / "Ayush Gupta")
        val exactMatch = contactsList.firstOrNull { it.name.equals(query.trim(), ignoreCase = true) }
        if (exactMatch != null) {
            return ContactResolutionResult.SingleMatch(exactMatch)
        }

        // Rule 2: Single partial match
        if (contactsList.size == 1) {
            return ContactResolutionResult.SingleMatch(contactsList[0])
        }

        // Rule 3: Multiple matches exist (e.g. "Sharma" matching "Ayush Sharma" & "Jay Sharma")
        return ContactResolutionResult.MultipleMatches(query, contactsList)
    }

    fun makeCall(contactNameOrNumber: String?): String {
        if (contactNameOrNumber.isNullOrBlank()) {
            return "Please specify a contact name or number to call."
        }

        val query = contactNameOrNumber.trim()
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya VANIE ko Contacts access dein taaki '$query' ko call laga sakein."
        }

        val result = resolveContactPrecision(query)

        return when (result) {
            is ContactResolutionResult.SingleMatch -> {
                val contact = result.contact
                val direct = initiateCellularCall(contact.number)
                if (direct) "Calling ${contact.name} (${contact.number})..."
                else "Opened dialer for ${contact.name} (grant Phone Call permission for instant calling)."
            }
            is ContactResolutionResult.MultipleMatches -> {
                val matchNames = result.matches.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")
                "Multiple contacts found for '$query': $matchNames. Please specify full name."
            }
            is ContactResolutionResult.NoMatch -> {
                if (isRawNumber) {
                    val direct = initiateCellularCall(query)
                    if (direct) "Calling $query..."
                    else "Opened dialer for $query (grant Phone Call permission for instant calling)."
                } else {
                    "No contact found for '$query'."
                }
            }
        }
    }

    fun makeWhatsAppCall(contactNameOrNumber: String?): String {
        if (contactNameOrNumber.isNullOrBlank()) {
            return "Please specify a contact name or number for WhatsApp call."
        }

        val query = contactNameOrNumber.trim()
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya Contacts access allow karein."
        }

        val result = resolveContactPrecision(query)

        val targetNumber: String?
        val displayLabel: String
        when (result) {
            is ContactResolutionResult.SingleMatch -> {
                targetNumber = result.contact.number
                displayLabel = result.contact.name
            }
            is ContactResolutionResult.MultipleMatches -> {
                val matchNames = result.matches.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")
                return "Multiple contacts found for WhatsApp call '$query': $matchNames. Please specify full name."
            }
            is ContactResolutionResult.NoMatch -> {
                if (!isRawNumber) return "No contact found for WhatsApp call '$query'."
                targetNumber = query
                displayLabel = query
            }
        }

        val cleanNumber = targetNumber.replace("[^0-9+]".toRegex(), "")
        return try {
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage("com.whatsapp")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            "Opened WhatsApp chat for $displayLabel to place call."
        } catch (e: Exception) {
            "Could not start WhatsApp call for $displayLabel."
        }
    }

    fun prepareWhatsAppDraft(contactNameOrNumber: String?, messageText: String?): String {
        if (contactNameOrNumber.isNullOrBlank()) {
            return "Please specify a recipient for the WhatsApp message."
        }

        val query = contactNameOrNumber.trim()
        val body = messageText?.takeIf { it.isNotBlank() } ?: "Hello from VANIE!"
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya Contacts permission allow karein taaki '$query' ka number mil sake."
        }

        val result = resolveContactPrecision(query)

        return when (result) {
            is ContactResolutionResult.SingleMatch -> {
                val contact = result.contact
                pendingDraft = PendingMessageDraft(contact.name, contact.number, body, isWhatsApp = true)
                "Drafted WhatsApp message for ${contact.name}: '$body'. Say 'Send it' or 'Bhej do' to confirm, or 'Cancel' to discard!"
            }
            is ContactResolutionResult.MultipleMatches -> {
                val matchNames = result.matches.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")
                "Multiple contacts found for '$query': $matchNames. Specify exact contact name to draft message."
            }
            is ContactResolutionResult.NoMatch -> {
                if (isRawNumber) {
                    pendingDraft = PendingMessageDraft(query, query, body, isWhatsApp = true)
                    "Drafted WhatsApp message for $query: '$body'. Say 'Send it' or 'Bhej do' to confirm!"
                } else {
                    "No contact found for '$query'. Please give exact contact name or phone number."
                }
            }
        }
    }

    fun cancelPendingDraft(): String {
        val existing = pendingDraft
        pendingDraft = null
        return if (existing != null) {
            "Cancelled draft message for ${existing.contactName}."
        } else {
            "No pending draft to cancel."
        }
    }

    fun hasPendingDraft(): Boolean = pendingDraft != null

    fun confirmAndSendPendingDraft(): String {
        val draft = pendingDraft ?: return "No pending draft message to send."

        if (!draft.isWhatsApp) {
            pendingDraft = null
            return sendSms(draft.number, draft.messageText)
        }

        return try {
            val cleanNumber = draft.number.replace("[^0-9+]".toRegex(), "")
            val encodedMsg = URLEncoder.encode(draft.messageText, "UTF-8")
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber&text=$encodedMsg"
            val autoSendReady = VanieAccessibilityService.isConnected()
            if (autoSendReady) {
                VanieAccessibilityService.pendingWhatsAppMessage = draft.messageText
                VanieAccessibilityService.isAutomationQueued = true
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage("com.whatsapp")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            pendingDraft = null
            if (autoSendReady) {
                "Sending WhatsApp message to ${draft.contactName} via Accessibility automation!"
            } else {
                "Opened WhatsApp chat for ${draft.contactName} with message pre-filled. Tap Send (or enable VANIE Accessibility for auto-send)."
            }
        } catch (e: Exception) {
            VanieAccessibilityService.isAutomationQueued = false
            VanieAccessibilityService.pendingWhatsAppMessage = null
            pendingDraft = null
            "Could not send WhatsApp message: ${e.message}"
        }
    }

    private fun initiateCellularCall(phoneNumber: String): Boolean {
        val cleanNumber = phoneNumber.replace("[^0-9+]".toRegex(), "")
        if (hasPermission(Manifest.permission.CALL_PHONE)) {
            try {
                val intent = Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$cleanNumber")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(intent)
                return true
            } catch (_: SecurityException) {
            }
        }
        val dialIntent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$cleanNumber")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        appContext.startActivity(dialIntent)
        return false
    }

    fun sendSms(contactNameOrNumber: String?, messageText: String?): String {
        if (contactNameOrNumber.isNullOrBlank()) {
            showToast("Specify a recipient for SMS")
            return "Please specify a recipient for SMS."
        }

        val query = contactNameOrNumber.trim()
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya Contacts access allow karein."
        }

        val textToSend = messageText?.takeIf { it.isNotBlank() } ?: "Hello from VANIE!"
        val result = resolveContactPrecision(query)
        val phoneNumber = when (result) {
            is ContactResolutionResult.SingleMatch -> result.contact.number
            is ContactResolutionResult.MultipleMatches -> {
                val matchNames = result.matches.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")
                return "Multiple contacts found for '$query': $matchNames. Please specify full name."
            }
            else -> {
                if (isRawNumber) query
                else return "No contact found for '$query'. Please specify full contact name or phone number."
            }
        }

        if (hasPermission(Manifest.permission.SEND_SMS)) {
            try {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    appContext.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                if (smsManager != null) {
                    val parts = smsManager.divideMessage(textToSend)
                    if (parts != null && parts.size > 1) {
                        smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(phoneNumber, null, textToSend, null, null)
                    }
                    showToast("SMS sent to $query")
                    return "SMS sent to $query."
                }
            } catch (_: Exception) {
            }
        }

        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$phoneNumber")
                putExtra("sms_body", textToSend)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            "Opened SMS composer for $query (grant SEND_SMS permission for instant direct sending)."
        } catch (ex: Exception) {
            showToast("Could not send SMS: ${ex.message}")
            "Could not send SMS to $query."
        }
    }

    fun sendWhatsAppMessage(contactNameOrNumber: String?, messageText: String?): String {
        return prepareWhatsAppDraft(contactNameOrNumber, messageText)
    }

    fun replyToRecentMessage(senderOrApp: String?, replyText: String?): String {
        val body = replyText?.trim().orEmpty()
        if (body.isBlank()) {
            return "Please tell me what reply message to send."
        }
        val (ok, msg) = VanieNotificationService.replyToNotification(senderOrApp, body)
        if (ok) return msg

        // Fallback to SMS/WhatsApp draft if sender name matches a saved contact
        if (!senderOrApp.isNullOrBlank()) {
            val resolved = resolveContactPrecision(senderOrApp)
            if (resolved is ContactResolutionResult.SingleMatch) {
                return prepareWhatsAppDraft(resolved.contact.name, body)
            }
        }
        return msg
    }

    fun rejectCallAndSendBusyReply(customReply: String?): String {
        val callEnded = VanieCallReceiver().cutCall(appContext)
        val callerNum = VanieCallReceiver.lastCallerNumber
        val replyBody = customReply?.takeIf { it.isNotBlank() }
            ?: "Sorry, I can't take your call right now. I'll call you back shortly."
        if (callerNum.isNullOrBlank()) {
            return if (callEnded) "Call disconnected. No caller number available for SMS reply."
            else "No active ringing call found."
        }
        val smsStatus = sendSms(callerNum, replyBody)
        return if (callEnded) {
            "Call disconnected and sent reply: $smsStatus"
        } else {
            "Sent reply to last caller: $smsStatus"
        }
    }

    fun setSpeakerphone(enabled: Boolean): String {
        return try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "Audio service unavailable."
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = enabled
            if (enabled) "Speakerphone turned ON." else "Speakerphone turned OFF."
        } catch (e: Exception) {
            "Could not toggle speakerphone: ${e.message}"
        }
    }

    fun setCallMicMute(muted: Boolean): String {
        val ok = VanieCallReceiver().muteActiveCallMic(appContext, muted)
        return if (ok) {
            if (muted) "Call microphone muted." else "Call microphone unmuted."
        } else {
            "Could not change call mic mute state."
        }
    }

    fun muteOrSilenceCurrentCall(): String {
        val receiver = VanieCallReceiver()
        return when (VanieCallReceiver.currentCallPhase) {
            CallPhase.RINGING -> {
                if (receiver.silenceCallRinger(appContext)) "Incoming call ringer muted."
                else "Silenced call alerts."
            }
            CallPhase.OFFHOOK -> setCallMicMute(true)
            CallPhase.IDLE -> {
                val ok = receiver.muteActiveCallMic(appContext, true)
                if (ok) "Microphone muted." else "No active call found to mute."
            }
        }
    }

    fun unmuteCurrentCall(): String {
        return setCallMicMute(false)
    }

    fun getCallerInfo(): String = VanieCallReceiver.getCallerInfoSummary()

    fun resolvePhoneNumber(number: String): String? {
        try {
            val contentResolver = context.contentResolver
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            val cursor = contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        return it.getString(nameIndex)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
}

