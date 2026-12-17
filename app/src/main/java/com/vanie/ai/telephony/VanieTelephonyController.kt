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

class VanieTelephonyController(private val context: Context) {

    var pendingDraft: PendingMessageDraft?
        get() {
            val active = VaniePendingActionStore.getActive() ?: return null
            val sel = active.selectedContact ?: return null
            return if ((active.kind == PendingActionKind.WHATSAPP_MESSAGE || active.kind == PendingActionKind.SMS) &&
                !active.messageBody.isNullOrBlank()
            ) {
                PendingMessageDraft(
                    contactName = sel.name,
                    number = sel.number,
                    messageText = active.messageBody,
                    isWhatsApp = active.kind == PendingActionKind.WHATSAPP_MESSAGE
                )
            } else null
        }
        set(value) {
            if (value == null) {
                VaniePendingActionStore.clear()
            } else {
                VaniePendingActionStore.set(
                    PendingTelephonyInteraction(
                        kind = if (value.isWhatsApp) PendingActionKind.WHATSAPP_MESSAGE else PendingActionKind.SMS,
                        step = PendingStep.AWAITING_FINAL_CONFIRM,
                        originalQuery = value.contactName,
                        selectedContact = ResolvedContact("", value.contactName, value.number),
                        messageBody = value.messageText
                    )
                )
            }
        }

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
     * Loads device phone contacts completely offline and runs fuzzy + phonetic disambiguation
     * so misspelled ASR names ("Rhaul" -> "Rahul") and duplicate contacts resolve reliably.
     */
    fun loadAllPhoneContactsOffline(limit: Int = 1500): List<ResolvedContact> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val contactsList = mutableListOf<ResolvedContact>()
        try {
            val cursor = appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )
            cursor?.use {
                val idIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (it.moveToNext() && contactsList.size < limit) {
                    val id = if (idIdx != -1) it.getString(idIdx).orEmpty() else ""
                    val name = if (nameIdx != -1) it.getString(nameIdx).orEmpty().trim() else ""
                    val number = if (numIdx != -1) it.getString(numIdx).orEmpty().trim() else ""
                    if (name.isNotBlank() && number.isNotBlank()) {
                        contactsList.add(ResolvedContact(id, name, number))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return contactsList
    }

    fun resolveContactPrecision(query: String): ContactResolutionResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return ContactResolutionResult.NoMatch
        }
        val allContacts = loadAllPhoneContactsOffline()
        return VanieContactMatcher.rankCandidates(cleanQuery, allContacts)
    }

    fun getPendingInteraction(): PendingTelephonyInteraction? = VaniePendingActionStore.getActive()

    fun hasPendingDraft(): Boolean = VaniePendingActionStore.hasActive()

    fun isAwaitingMessageBody(): Boolean =
        VaniePendingActionStore.getActive()?.step == PendingStep.AWAITING_MESSAGE_BODY

    fun isAwaitingContactChoice(): Boolean =
        VaniePendingActionStore.getActive()?.step == PendingStep.AWAITING_CONTACT_CHOICE

    fun makeCall(contactNameOrNumber: String?): String =
        prepareCallWithConfirmation(contactNameOrNumber, isWhatsApp = false)

    fun makeWhatsAppCall(contactNameOrNumber: String?): String =
        prepareCallWithConfirmation(contactNameOrNumber, isWhatsApp = true)

    fun prepareSmsWithConfirmation(contactNameOrNumber: String?, messageText: String?): String =
        prepareMessageWithConfirmation(contactNameOrNumber, messageText, isWhatsApp = false)

    fun prepareWhatsAppDraft(contactNameOrNumber: String?, messageText: String?): String =
        prepareMessageWithConfirmation(contactNameOrNumber, messageText, isWhatsApp = true)

    private fun prepareCallWithConfirmation(contactNameOrNumber: String?, isWhatsApp: Boolean): String {
        val kind = if (isWhatsApp) PendingActionKind.WHATSAPP_CALL else PendingActionKind.CALL
        val callLabel = if (isWhatsApp) "WhatsApp call" else "call"
        if (contactNameOrNumber.isNullOrBlank()) {
            return "Please specify which contact name or number to $callLabel."
        }

        val query = contactNameOrNumber.trim()
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya VANIE ko Contacts access dein taaki '$query' ko search kar sakein."
        }

        if (isRawNumber) {
            val contact = ResolvedContact("", query, query)
            VaniePendingActionStore.set(
                PendingTelephonyInteraction(
                    kind = kind,
                    step = PendingStep.AWAITING_FINAL_CONFIRM,
                    originalQuery = query,
                    selectedContact = contact
                )
            )
            return "Should I place a $callLabel to $query? Say Yes / Agree to call, or No / Disagree to cancel."
        }

        return when (val result = resolveContactPrecision(query)) {
            is ContactResolutionResult.SingleMatch -> {
                val c = result.contact
                VaniePendingActionStore.set(
                    PendingTelephonyInteraction(
                        kind = kind,
                        step = PendingStep.AWAITING_FINAL_CONFIRM,
                        originalQuery = query,
                        selectedContact = c
                    )
                )
                "Main **${c.name}** (${c.number}) ko $callLabel karne ke liye ready hoon. Call lagayein? Yes / Agree bolein, ya No / Cancel."
            }
            is ContactResolutionResult.MultipleMatches -> {
                VaniePendingActionStore.set(
                    PendingTelephonyInteraction(
                        kind = kind,
                        step = PendingStep.AWAITING_CONTACT_CHOICE,
                        originalQuery = query,
                        candidates = result.matches
                    )
                )
                val listText = result.matches.mapIndexed { i, c ->
                    "${i + 1}. ${c.name} (${c.number})"
                }.joinToString("\n")
                "'$query' naam se ek se zyada contacts mile hain:\n$listText\nBatayein kisko $callLabel karna hai—1, 2 ya poora naam bolein, ya Cancel."
            }
            is ContactResolutionResult.NoMatch -> {
                VaniePendingActionStore.clear()
                "Contacts me '$query' naam ka koi number nahi mila. Kripya sahi naam ya phone number batayein."
            }
        }
    }

    private fun prepareMessageWithConfirmation(
        contactNameOrNumber: String?,
        messageText: String?,
        isWhatsApp: Boolean
    ): String {
        val kind = if (isWhatsApp) PendingActionKind.WHATSAPP_MESSAGE else PendingActionKind.SMS
        val channel = if (isWhatsApp) "WhatsApp" else "SMS"
        if (contactNameOrNumber.isNullOrBlank()) {
            return "Please specify a recipient for the $channel message."
        }

        val query = contactNameOrNumber.trim()
        val cleanBody = messageText?.trim()?.takeIf { it.isNotBlank() }
        val isRawNumber = query.matches(Regex("^[+0-9\\s\\-()]{3,}$"))
        if (!isRawNumber && !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return "Contacts permission missing! Kripya Contacts permission allow karein taaki '$query' ka number mil sake."
        }

        if (isRawNumber) {
            return stageSelectedRecipientForMessage(
                kind = kind,
                originalQuery = query,
                contact = ResolvedContact("", query, query),
                body = cleanBody
            )
        }

        return when (val result = resolveContactPrecision(query)) {
            is ContactResolutionResult.SingleMatch -> {
                stageSelectedRecipientForMessage(kind, query, result.contact, cleanBody)
            }
            is ContactResolutionResult.MultipleMatches -> {
                VaniePendingActionStore.set(
                    PendingTelephonyInteraction(
                        kind = kind,
                        step = PendingStep.AWAITING_CONTACT_CHOICE,
                        originalQuery = query,
                        candidates = result.matches,
                        messageBody = cleanBody
                    )
                )
                val listText = result.matches.mapIndexed { i, c ->
                    "${i + 1}. ${c.name} (${c.number})"
                }.joinToString("\n")
                "'$query' naam se multiple contacts mile hain:\n$listText\nBatayein $channel kis par bhejna hai—1, 2 ya poora naam bolein, ya Cancel."
            }
            is ContactResolutionResult.NoMatch -> {
                VaniePendingActionStore.clear()
                "Contacts me '$query' nahi mila. Kripya exact contact name ya number batayein."
            }
        }
    }

    private fun stageSelectedRecipientForMessage(
        kind: PendingActionKind,
        originalQuery: String,
        contact: ResolvedContact,
        body: String?
    ): String {
        val channel = if (kind == PendingActionKind.WHATSAPP_MESSAGE) "WhatsApp" else "SMS"
        if (body.isNullOrBlank()) {
            VaniePendingActionStore.set(
                PendingTelephonyInteraction(
                    kind = kind,
                    step = PendingStep.AWAITING_MESSAGE_BODY,
                    originalQuery = originalQuery,
                    selectedContact = contact
                )
            )
            return "Contact mila: **${contact.name}** (${contact.number}). $channel par kya message likhna hai?"
        }
        VaniePendingActionStore.set(
            PendingTelephonyInteraction(
                kind = kind,
                step = PendingStep.AWAITING_FINAL_CONFIRM,
                originalQuery = originalQuery,
                selectedContact = contact,
                messageBody = body
            )
        )
        return "**${contact.name}** (${contact.number}) ko $channel draft ready hai: \"$body\". Kya main bhej dun? Yes / Agree bolein, ya No / Cancel."
    }

    fun selectCandidateFromPending(choiceInput: String): String {
        val active = VaniePendingActionStore.getActive()
            ?: return "No contact choice is currently waiting."
        if (VanieContactMatcher.isRejectPhrase(choiceInput)) {
            VaniePendingActionStore.clear()
            return "Cancelled ${active.kind.name.lowercase().replace('_', ' ')}."
        }
        val picked = VanieContactMatcher.parseSpokenCandidateChoice(choiceInput, active.candidates)
        if (picked == null) {
            val listText = active.candidates.mapIndexed { i, c -> "${i + 1}. ${c.name}" }.joinToString(", ")
            return "Samajh nahi aaya. Inme se choose karein: $listText, ya Cancel bolein."
        }
        return when (active.kind) {
            PendingActionKind.CALL, PendingActionKind.WHATSAPP_CALL -> {
                val label = if (active.kind == PendingActionKind.WHATSAPP_CALL) "WhatsApp call" else "call"
                VaniePendingActionStore.set(
                    active.copy(
                        step = PendingStep.AWAITING_FINAL_CONFIRM,
                        selectedContact = picked,
                        createdAtMs = System.currentTimeMillis()
                    )
                )
                "**${picked.name}** (${picked.number}) selected. Kya main abhi $label lagaun? Yes / Agree bolein, ya No / Cancel."
            }
            PendingActionKind.SMS, PendingActionKind.WHATSAPP_MESSAGE -> {
                stageSelectedRecipientForMessage(active.kind, active.originalQuery, picked, active.messageBody)
            }
        }
    }

    fun supplyPendingMessageBody(bodyText: String): String {
        val active = VaniePendingActionStore.getActive()
            ?: return "No message recipient is waiting."
        val clean = bodyText.trim()
        if (VanieContactMatcher.isRejectPhrase(clean)) {
            VaniePendingActionStore.clear()
            return "Cancelled message draft."
        }
        if (clean.isBlank()) {
            return "Please say the message you want to send."
        }
        val target = active.selectedContact ?: return "Recipient selection missing."
        return stageSelectedRecipientForMessage(active.kind, active.originalQuery, target, clean)
    }

    fun confirmPendingInteraction(): String {
        val active = VaniePendingActionStore.getActive()
            ?: return "No pending call or message confirmation right now."
        val target = active.selectedContact ?: return selectCandidateFromPending("1")
        return when (active.kind) {
            PendingActionKind.CALL -> {
                VaniePendingActionStore.clear()
                val direct = initiateCellularCall(target.number)
                if (direct) "Calling ${target.name} (${target.number})..."
                else "Opened dialer for ${target.name} (grant Phone Call permission for instant direct calling)."
            }
            PendingActionKind.WHATSAPP_CALL -> {
                VaniePendingActionStore.clear()
                executeWhatsAppCallIntent(target.number, target.name)
            }
            PendingActionKind.SMS -> {
                val body = active.messageBody
                if (body.isNullOrBlank()) {
                    "Message text empty hai. Batayein kya SMS bhejna hai?"
                } else {
                    VaniePendingActionStore.clear()
                    sendSmsDirect(target.number, target.name, body)
                }
            }
            PendingActionKind.WHATSAPP_MESSAGE -> {
                val body = active.messageBody
                if (body.isNullOrBlank()) {
                    "Message text empty hai. Batayein WhatsApp par kya bhejna hai?"
                } else {
                    executeWhatsAppSend(target.name, target.number, body)
                }
            }
        }
    }

    fun cancelPendingInteraction(): String {
        val existing = VaniePendingActionStore.getActive()
        VaniePendingActionStore.clear()
        return if (existing != null) {
            val targetName = existing.selectedContact?.name ?: existing.originalQuery
            "Cancelled action for $targetName."
        } else {
            "No pending draft or call confirmation to cancel."
        }
    }

    private fun executeWhatsAppCallIntent(number: String, displayLabel: String): String {
        val cleanNumber = number.replace("[^0-9+]".toRegex(), "")
        return try {
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage("com.whatsapp")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            "Opened WhatsApp chat for $displayLabel to place call."
        } catch (_: Exception) {
            "Could not start WhatsApp call for $displayLabel."
        }
    }

    fun cancelPendingDraft(): String = cancelPendingInteraction()

    fun confirmAndSendPendingDraft(): String = confirmPendingInteraction()

    private fun executeWhatsAppSend(contactName: String, number: String, body: String): String {
        return try {
            val cleanNumber = number.replace("[^0-9+]".toRegex(), "")
            val encodedMsg = URLEncoder.encode(body, "UTF-8")
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber&text=$encodedMsg"
            val autoSendReady = VanieAccessibilityService.isConnected()
            if (autoSendReady) {
                VanieAccessibilityService.pendingWhatsAppMessage = body
                VanieAccessibilityService.isAutomationQueued = true
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage("com.whatsapp")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            VaniePendingActionStore.clear()
            if (autoSendReady) {
                "Sending WhatsApp message to $contactName via Accessibility automation!"
            } else {
                "Opened WhatsApp chat for $contactName with message pre-filled. Tap Send (or enable VANIE Accessibility for auto-send)."
            }
        } catch (e: Exception) {
            VanieAccessibilityService.isAutomationQueued = false
            VanieAccessibilityService.pendingWhatsAppMessage = null
            VaniePendingActionStore.clear()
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

    fun sendSms(contactNameOrNumber: String?, messageText: String?): String =
        prepareSmsWithConfirmation(contactNameOrNumber, messageText)

    fun sendSmsDirect(phoneNumber: String, displayName: String, textToSend: String): String {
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
                    showToast("SMS sent to $displayName")
                    return "SMS sent to $displayName."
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
            "Opened SMS composer for $displayName (grant SEND_SMS permission for instant direct sending)."
        } catch (ex: Exception) {
            showToast("Could not send SMS: ${ex.message}")
            "Could not send SMS to $displayName."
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
        val smsStatus = sendSmsDirect(callerNum, callerLabelOrFallback(callerNum), replyBody)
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

    private fun callerLabelOrFallback(num: String): String =
        VanieCallReceiver.lastCallerName?.takeIf { it.isNotBlank() } ?: num
}

