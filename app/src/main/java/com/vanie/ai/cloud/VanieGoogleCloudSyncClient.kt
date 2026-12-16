package com.vanie.ai.cloud

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.vanie.ai.api.HttpTransport
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.ui.screens.ChatMessage
import java.net.URLEncoder
import java.util.Calendar
import java.util.UUID

data class GooglePeopleProfile(
    val ok: Boolean,
    val displayName: String = "",
    val email: String = "",
    val googleSub: String = "",
    val photoUrl: String = "",
    val age: Int? = null,
    val mainLocation: String = "",
    val error: String? = null
)

data class CloudProfileData(
    val name: String = "Friend",
    val age: Int? = null,
    val city: String = "",
    val bio: String = "",
    val ttsEnabled: Boolean = false,
    val speechRate: Float = 1.0f,
    val typingAnimationEnabled: Boolean = true,
    val conciseMode: Boolean = false,
    val autoListenAfterReply: Boolean = false
)

data class CloudSyncPayload(
    val schemaVersion: Int = 1,
    val updatedAtMs: Long = 0L,
    val googleEmail: String = "",
    val profile: CloudProfileData = CloudProfileData(),
    val messages: List<ChatMessage> = emptyList()
)

data class CloudUploadResult(
    val ok: Boolean,
    val fileId: String = "",
    val updatedAtMs: Long = 0L,
    val error: String? = null
)

/**
 * Pure REST client for:
 * 1. Google People API (name, email, high-res photo, birthday -> age, primary address/location).
 * 2. Google Drive `appDataFolder` private cloud backup & restore for user profile + chat history.
 */
class VanieGoogleCloudSyncClient(
    private val transport: HttpTransport = VanieOnlineApiClient.defaultHttpTransport
) {
    private val gson = Gson()

    fun fetchGooglePeopleProfile(accessToken: String): GooglePeopleProfile {
        if (accessToken.isBlank()) {
            return GooglePeopleProfile(ok = false, error = "Missing Google OAuth token")
        }
        val url = "https://people.googleapis.com/v1/people/me" +
            "?personFields=names,photos,birthdays,addresses,emailAddresses"
        val res = transport.execute(
            url = url,
            method = "GET",
            headers = mapOf("Authorization" to "Bearer $accessToken"),
            body = null
        )
        if (res.statusCode in 200..299 && res.body.isNotBlank()) {
            return parsePeopleApiResponse(res.body)
        }
        val basicFallback = fetchGoogleUserInfo(accessToken)
        if (basicFallback.ok) return basicFallback
        return GooglePeopleProfile(
            ok = false,
            error = res.error ?: "Google profile request returned HTTP ${res.statusCode}"
        )
    }

    fun fetchGoogleUserInfo(accessToken: String): GooglePeopleProfile {
        if (accessToken.isBlank()) {
            return GooglePeopleProfile(ok = false, error = "Missing Google OAuth token")
        }
        val res = transport.execute(
            url = "https://www.googleapis.com/oauth2/v3/userinfo",
            method = "GET",
            headers = mapOf("Authorization" to "Bearer $accessToken"),
            body = null
        )
        if (res.statusCode !in 200..299 || res.body.isBlank()) {
            return GooglePeopleProfile(
                ok = false,
                error = res.error ?: "UserInfo HTTP ${res.statusCode}"
            )
        }
        return parseUserInfoResponse(res.body)
    }

    fun findCloudBackupFileId(accessToken: String): String? {
        if (accessToken.isBlank()) return null
        val q = URLEncoder.encode("name='$CLOUD_BACKUP_FILE_NAME' and trashed=false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?spaces=appDataFolder&q=$q&fields=files(id,name,modifiedTime)&orderBy=modifiedTime%20desc&pageSize=3"
        val res = transport.execute(
            url = url,
            method = "GET",
            headers = mapOf("Authorization" to "Bearer $accessToken"),
            body = null
        )
        if (res.statusCode !in 200..299 || res.body.isBlank()) return null
        return parseDriveFileListFirstId(res.body)
    }

    fun downloadCloudBackup(accessToken: String, fileId: String): CloudSyncPayload? {
        if (accessToken.isBlank() || fileId.isBlank()) return null
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
        val res = transport.execute(
            url = url,
            method = "GET",
            headers = mapOf("Authorization" to "Bearer $accessToken"),
            body = null
        )
        if (res.statusCode !in 200..299 || res.body.isBlank()) return null
        return parseCloudSyncPayload(res.body)
    }

    fun uploadCloudBackup(
        accessToken: String,
        existingFileId: String?,
        payload: CloudSyncPayload
    ): CloudUploadResult {
        if (accessToken.isBlank()) {
            return CloudUploadResult(ok = false, error = "Missing Google OAuth token")
        }
        val boundary = "vanie_sync_${UUID.randomUUID().toString().replace("-", "")}"
        val isUpdate = !existingFileId.isNullOrBlank()
        val metadataMap = if (isUpdate) {
            mapOf("name" to CLOUD_BACKUP_FILE_NAME)
        } else {
            mapOf("name" to CLOUD_BACKUP_FILE_NAME, "parents" to listOf("appDataFolder"))
        }
        val metadataJson = gson.toJson(metadataMap)
        val payloadJson = gson.toJson(payload)

        val multipartBody = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadataJson).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(payloadJson).append("\r\n")
            append("--").append(boundary).append("--\r\n")
        }

        val url = if (isUpdate) {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart&fields=id"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
        }
        val headers = mutableMapOf(
            "Authorization" to "Bearer $accessToken",
            "Content-Type" to "multipart/related; boundary=$boundary"
        )
        if (isUpdate) {
            // Works uniformly across all Android HTTP stacks without PATCH quirk
            headers["X-HTTP-Method-Override"] = "PATCH"
        }

        val res = transport.execute(
            url = url,
            method = "POST",
            headers = headers,
            body = multipartBody
        )
        if (res.statusCode !in 200..299) {
            // If existing file ID was stale (e.g. deleted from Drive), fall back to creating a fresh file once
            if (isUpdate && res.statusCode == 404) {
                return uploadCloudBackup(accessToken, null, payload)
            }
            return CloudUploadResult(
                ok = false,
                error = res.error ?: "Google Drive upload returned HTTP ${res.statusCode}"
            )
        }
        val returnedId = try {
            JsonParser.parseString(res.body).asJsonObject.get("id")?.asString?.trim()
        } catch (_: Exception) {
            null
        } ?: existingFileId.orEmpty()

        return CloudUploadResult(
            ok = returnedId.isNotBlank(),
            fileId = returnedId,
            updatedAtMs = payload.updatedAtMs
        )
    }

    companion object {
        const val CLOUD_BACKUP_FILE_NAME = "vanie_cloud_state.json"

        fun computeAgeFromBirthDate(
            birthYear: Int,
            birthMonth: Int,
            birthDay: Int,
            referenceCalendar: Calendar = Calendar.getInstance()
        ): Int? {
            if (birthYear !in 1900..referenceCalendar.get(Calendar.YEAR)) return null
            val currentYear = referenceCalendar.get(Calendar.YEAR)
            val currentMonth = referenceCalendar.get(Calendar.MONTH) + 1 // Calendar.MONTH is 0-based
            val currentDay = referenceCalendar.get(Calendar.DAY_OF_MONTH)

            var age = currentYear - birthYear
            if (birthMonth in 1..12) {
                if (currentMonth < birthMonth || (currentMonth == birthMonth && birthDay in 1..31 && currentDay < birthDay)) {
                    age--
                }
            }
            return age.takeIf { it in 1..130 }
        }

        fun normalizeAvatarUrlHighRes(rawUrl: String): String {
            val clean = rawUrl.trim()
            if (clean.isEmpty()) return ""
            return if (clean.contains("googleusercontent.com") && clean.contains("=s")) {
                clean.replace(Regex("=s\\d+(-c)?"), "=s512-c")
            } else {
                clean
            }
        }

        fun parsePeopleApiResponse(
            jsonStr: String,
            referenceCalendar: Calendar = Calendar.getInstance()
        ): GooglePeopleProfile {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val resourceName = root.get("resourceName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val sub = resourceName.removePrefix("people/")

                val namesArr = root.getAsJsonArray("names")
                val displayName = namesArr?.firstOrNull()?.asJsonObject
                    ?.get("displayName")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()

                val emailsArr = root.getAsJsonArray("emailAddresses")
                val email = emailsArr?.firstOrNull()?.asJsonObject
                    ?.get("value")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()

                val photosArr = root.getAsJsonArray("photos")
                val rawPhotoUrl = photosArr?.firstOrNull()?.asJsonObject
                    ?.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val photoUrl = normalizeAvatarUrlHighRes(rawPhotoUrl)

                var parsedAge: Int? = null
                val birthdaysArr = root.getAsJsonArray("birthdays")
                if (birthdaysArr != null) {
                    for (entry in birthdaysArr) {
                        val dateObj = entry.asJsonObject.getAsJsonObject("date") ?: continue
                        val year = dateObj.get("year")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        val month = dateObj.get("month")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        val day = dateObj.get("day")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        val age = computeAgeFromBirthDate(year, month, day, referenceCalendar)
                        if (age != null) {
                            parsedAge = age
                            break
                        }
                    }
                }

                var mainLocation = ""
                val addressesArr = root.getAsJsonArray("addresses")
                if (addressesArr != null) {
                    for (entry in addressesArr) {
                        val addrObj = entry.asJsonObject
                        val city = addrObj.get("city")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val region = addrObj.get("region")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val country = addrObj.get("country")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val formatted = addrObj.get("formattedValue")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()

                        mainLocation = when {
                            city.isNotBlank() && region.isNotBlank() -> "$city, $region"
                            city.isNotBlank() && country.isNotBlank() -> "$city, $country"
                            city.isNotBlank() -> city
                            formatted.isNotBlank() -> formatted.replace("\n", ", ")
                            region.isNotBlank() -> region
                            country.isNotBlank() -> country
                            else -> ""
                        }
                        if (mainLocation.isNotBlank()) break
                    }
                }

                GooglePeopleProfile(
                    ok = true,
                    displayName = displayName,
                    email = email,
                    googleSub = sub,
                    photoUrl = photoUrl,
                    age = parsedAge,
                    mainLocation = mainLocation
                )
            } catch (e: Exception) {
                GooglePeopleProfile(ok = false, error = e.message ?: "Could not parse Google profile")
            }
        }

        fun parseUserInfoResponse(jsonStr: String): GooglePeopleProfile {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val sub = root.get("sub")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val displayName = root.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val email = root.get("email")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val rawPic = root.get("picture")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                GooglePeopleProfile(
                    ok = true,
                    displayName = displayName,
                    email = email,
                    googleSub = sub,
                    photoUrl = normalizeAvatarUrlHighRes(rawPic)
                )
            } catch (e: Exception) {
                GooglePeopleProfile(ok = false, error = e.message ?: "Could not parse Google user info")
            }
        }

        fun parseDriveFileListFirstId(jsonStr: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val files = root.getAsJsonArray("files") ?: return null
                files.firstOrNull()?.asJsonObject?.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseCloudSyncPayload(jsonStr: String): CloudSyncPayload? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val schemaVersion = root.get("schemaVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 1
                val updatedAtMs = root.get("updatedAtMs")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                val googleEmail = root.get("googleEmail")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

                val profileObj = root.getAsJsonObject("profile")
                val profileData = if (profileObj != null) {
                    fun pStr(k: String, d: String = ""): String =
                        profileObj.get(k)?.takeIf { !it.isJsonNull }?.asString ?: d
                    fun pBool(k: String, d: Boolean): Boolean =
                        profileObj.get(k)?.takeIf { !it.isJsonNull }?.asBoolean ?: d
                    fun pFloat(k: String, d: Float): Float =
                        profileObj.get(k)?.takeIf { !it.isJsonNull }?.asFloat ?: d

                    val pAge = profileObj.get("age")?.takeIf { !it.isJsonNull }?.asInt?.takeIf { it in 1..130 }
                    CloudProfileData(
                        name = pStr("name", "Friend").ifBlank { "Friend" },
                        age = pAge,
                        city = pStr("city"),
                        bio = pStr("bio"),
                        ttsEnabled = pBool("ttsEnabled", false),
                        speechRate = pFloat("speechRate", 1.0f).coerceIn(0.75f, 1.35f),
                        typingAnimationEnabled = pBool("typingAnimationEnabled", true),
                        conciseMode = pBool("conciseMode", false),
                        autoListenAfterReply = pBool("autoListenAfterReply", false)
                    )
                } else {
                    CloudProfileData()
                }

                val parsedMsgs = mutableListOf<ChatMessage>()
                val msgArr = root.getAsJsonArray("messages")
                if (msgArr != null) {
                    for (el in msgArr) {
                        val mObj = el.asJsonObject
                        val id = mObj.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val sender = mObj.get("sender")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val text = mObj.get("text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                        val timestamp = mObj.get("timestamp")?.takeIf { !it.isJsonNull }?.asString ?: "Cloud"
                        if (sender.isNotBlank() && text.isNotBlank()) {
                            parsedMsgs.add(
                                ChatMessage(
                                    id = id.ifBlank { UUID.randomUUID().toString() },
                                    sender = sender,
                                    text = text,
                                    timestamp = timestamp,
                                    animateTyping = false
                                )
                            )
                        }
                    }
                }

                CloudSyncPayload(
                    schemaVersion = schemaVersion,
                    updatedAtMs = updatedAtMs,
                    googleEmail = googleEmail,
                    profile = profileData,
                    messages = parsedMsgs
                )
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Restores saved cloud chat history seamlessly without duplicating existing messages
         * or losing offline unsynced messages created prior to signing in.
         */
        fun mergeMessagesForRestore(
            localMessages: List<ChatMessage>,
            cloudMessages: List<ChatMessage>,
            maxCount: Int = 120
        ): List<ChatMessage> {
            if (localMessages.isEmpty()) {
                return cloudMessages.map { it.copy(animateTyping = false) }.takeLast(maxCount)
            }
            if (cloudMessages.isEmpty()) {
                return localMessages.takeLast(maxCount)
            }
            val merged = mutableListOf<ChatMessage>()
            val seenIds = mutableSetOf<String>()
            val seenSignatures = mutableSetOf<String>()

            for (msg in cloudMessages + localMessages) {
                val sig = "${msg.sender}|${msg.timestamp}|${msg.text.trim()}"
                if (msg.id !in seenIds && sig !in seenSignatures) {
                    seenIds.add(msg.id)
                    seenSignatures.add(sig)
                    merged.add(msg.copy(animateTyping = false))
                }
            }
            return merged.takeLast(maxCount)
        }
    }
}
