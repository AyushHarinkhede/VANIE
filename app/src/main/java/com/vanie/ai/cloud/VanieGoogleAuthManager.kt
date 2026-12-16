@file:Suppress("DEPRECATION")

package com.vanie.ai.cloud

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.gson.JsonParser
import com.vanie.ai.R
import com.vanie.ai.api.HttpTransport
import com.vanie.ai.api.VanieOnlineApiClient
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

data class GoogleAuthResult(
    val ok: Boolean,
    val accessToken: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val deviceLinkedOnly: Boolean = false,
    val recoverIntent: Intent? = null,
    val error: String? = null
)

/**
 * Hybrid Google OAuth manager supporting:
 * 1. Native Android GoogleSignIn + GoogleAuthUtil with People & Drive AppData scopes.
 * 2. Universal RFC 7636 PKCE OAuth via Chrome Custom Tabs + 127.0.0.1 loopback when a
 *    Custom OAuth Client ID is supplied or when Play Services is unavailable.
 */
class VanieGoogleAuthManager(
    context: Context,
    private val transport: HttpTransport = VanieOnlineApiClient.defaultHttpTransport
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getCustomOAuthClientId(): String {
        val saved = prefs.getString(KEY_CUSTOM_CLIENT_ID, "")?.trim().orEmpty()
        if (saved.isNotBlank()) return saved
        return try {
            appContext.getString(R.string.google_web_client_id).trim()
        } catch (_: Exception) {
            ""
        }
    }

    fun setCustomOAuthClientId(clientId: String) {
        prefs.edit().putString(KEY_CUSTOM_CLIENT_ID, clientId.trim()).apply()
    }

    fun isPlayServicesAvailable(): Boolean {
        return try {
            GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    fun buildPlayServicesSignInClient(): GoogleSignInClient {
        val builder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestProfile()
        val webClientId = getCustomOAuthClientId()
        if (webClientId.isNotBlank()) {
            builder.requestIdToken(webClientId)
        }
        return GoogleSignIn.getClient(appContext, builder.build())
    }

    fun buildNativeSignInIntent(): Intent = buildPlayServicesSignInClient().signInIntent

    /**
     * Native Android system Google Account chooser that lets the user pick any signed-in Google
     * account on their phone without requiring a Google Cloud Console SHA-1 client upfront.
     */
    fun buildDeviceAccountChooserIntent(): Intent {
        return AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null
        )
    }

    fun extractChosenAccountEmail(data: Intent?): String? {
        return data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.trim()?.takeIf { it.isNotBlank() }
    }

    fun parseNativeSignInResult(data: Intent?): Result<GoogleSignInAccount> {
        return try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            Result.success(account)
        } catch (e: ApiException) {
            val msg = when (e.statusCode) {
                10 -> "NATIVE_OAUTH_UNREGISTERED"
                12500 -> "NATIVE_OAUTH_UNREGISTERED"
                12501 -> "Google sign-in canceled."
                7 -> "Network unavailable while signing in with Google."
                else -> "Google sign-in error (code ${e.statusCode})."
            }
            Result.failure(IllegalStateException(msg, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun fetchTokenForNativeAccount(account: GoogleSignInAccount): GoogleAuthResult {
        val email = account.email.orEmpty()
        val displayName = account.displayName.orEmpty()
        val photoUrl = account.photoUrl?.toString().orEmpty()
        val androidAccount = account.account
            ?: return if (email.isNotBlank()) {
                prefs.edit().putString(KEY_LINKED_EMAIL, email).apply()
                GoogleAuthResult(
                    ok = true,
                    email = email,
                    displayName = displayName.ifBlank { deriveFriendlyNameFromEmail(email) },
                    photoUrl = photoUrl,
                    deviceLinkedOnly = true
                )
            } else {
                GoogleAuthResult(ok = false, error = "Signed-in Google account unavailable.")
            }

        return fetchTokenOrFallbackForAccount(
            androidAccount = androidAccount,
            fallbackName = displayName,
            fallbackPhotoUrl = photoUrl
        )
    }

    fun fetchTokenForAccountEmail(email: String): GoogleAuthResult {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) {
            return GoogleAuthResult(ok = false, error = "No Google account selected.")
        }
        prefs.edit().putString(KEY_LINKED_EMAIL, cleanEmail).apply()
        return fetchTokenOrFallbackForAccount(
            androidAccount = Account(cleanEmail, "com.google"),
            fallbackName = deriveFriendlyNameFromEmail(cleanEmail),
            fallbackPhotoUrl = ""
        )
    }

    private fun fetchTokenOrFallbackForAccount(
        androidAccount: Account,
        fallbackName: String,
        fallbackPhotoUrl: String
    ): GoogleAuthResult {
        val email = androidAccount.name.orEmpty()
        if (email.isNotBlank()) {
            prefs.edit().putString(KEY_LINKED_EMAIL, email).apply()
        }
        val fullScopeString = "oauth2:" + ALL_SCOPES.joinToString(" ")
        try {
            val token = GoogleAuthUtil.getToken(appContext, androidAccount, fullScopeString)
            if (token.isNotBlank()) {
                return GoogleAuthResult(
                    ok = true,
                    accessToken = token,
                    email = email,
                    displayName = fallbackName,
                    photoUrl = fallbackPhotoUrl
                )
            }
        } catch (recoverable: UserRecoverableAuthException) {
            return GoogleAuthResult(
                ok = false,
                email = email,
                displayName = fallbackName,
                photoUrl = fallbackPhotoUrl,
                recoverIntent = recoverable.intent,
                error = "Approve Google access"
            )
        } catch (_: Exception) {
            // Fall through to basic userinfo scopes
        }

        val basicScopeString = "oauth2:" + BASIC_SCOPES.joinToString(" ")
        try {
            val basicToken = GoogleAuthUtil.getToken(appContext, androidAccount, basicScopeString)
            if (basicToken.isNotBlank()) {
                return GoogleAuthResult(
                    ok = true,
                    accessToken = basicToken,
                    email = email,
                    displayName = fallbackName,
                    photoUrl = fallbackPhotoUrl
                )
            }
        } catch (recoverable: UserRecoverableAuthException) {
            return GoogleAuthResult(
                ok = false,
                email = email,
                displayName = fallbackName,
                photoUrl = fallbackPhotoUrl,
                recoverIntent = recoverable.intent,
                error = "Approve Google access"
            )
        } catch (_: Exception) {
            // Device-linked Google account fallback when APK SHA-1 is not registered on Cloud Console
        }

        return GoogleAuthResult(
            ok = true,
            email = email,
            displayName = fallbackName.ifBlank { deriveFriendlyNameFromEmail(email) },
            photoUrl = fallbackPhotoUrl,
            deviceLinkedOnly = true
        )
    }

    /**
     * Resolves a fresh access token silently via either saved PKCE refresh_token, Play Services last account,
     * or linked device Google account.
     */
    fun getValidAccessTokenSilently(): GoogleAuthResult {
        val cachedPkceToken = prefs.getString(KEY_PKCE_ACCESS_TOKEN, "").orEmpty()
        val cachedExpMs = prefs.getLong(KEY_PKCE_EXPIRES_AT_MS, 0L)
        if (cachedPkceToken.isNotBlank() && System.currentTimeMillis() < (cachedExpMs - 60_000L)) {
            return GoogleAuthResult(ok = true, accessToken = cachedPkceToken)
        }

        val refreshToken = prefs.getString(KEY_PKCE_REFRESH_TOKEN, "").orEmpty()
        val clientId = getCustomOAuthClientId()
        if (refreshToken.isNotBlank() && clientId.isNotBlank()) {
            val refreshed = refreshPkceAccessToken(clientId, refreshToken)
            if (refreshed.ok) return refreshed
        }

        val lastNative = GoogleSignIn.getLastSignedInAccount(appContext)
        if (lastNative != null) {
            return fetchTokenForNativeAccount(lastNative)
        }

        val savedEmail = prefs.getString(KEY_LINKED_EMAIL, "").orEmpty()
        if (savedEmail.isNotBlank()) {
            return fetchTokenForAccountEmail(savedEmail)
        }
        return GoogleAuthResult(ok = false, error = "Not signed in with Google.")
    }

    /**
     * Universal OAuth 2.0 PKCE browser sign-in flow using a localhost 127.0.0.1 loopback listener.
     * Blocks on background caller thread while waiting up to 2 minutes for user consent in Chrome Custom Tabs.
     */
    fun signInWithPkceBrowser(launcherActivityContext: Context, clientId: String): GoogleAuthResult {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isBlank()) {
            return GoogleAuthResult(ok = false, error = "Enter a valid Google OAuth Client ID first.")
        }

        val verifier = generateCodeVerifier()
        val challenge = computeS256CodeChallenge(verifier)
        val expectedState = generateCodeVerifier().take(24)

        var server: ServerSocket? = null
        return try {
            server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            server.soTimeout = 120_000
            val port = server.localPort
            val redirectUri = "http://127.0.0.1:$port/oauth2callback"

            val authUrl = "https://accounts.google.com/o/oauth2/v2/auth?" + listOf(
                "client_id=" + enc(cleanClientId),
                "redirect_uri=" + enc(redirectUri),
                "response_type=code",
                "scope=" + enc(ALL_SCOPES.joinToString(" ")),
                "code_challenge=" + enc(challenge),
                "code_challenge_method=S256",
                "state=" + enc(expectedState),
                "access_type=offline",
                "prompt=consent"
            ).joinToString("&")

            val intent = CustomTabsIntent.Builder().build().intent.apply {
                data = Uri.parse(authUrl)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launcherActivityContext.startActivity(intent)

            var authCode: String? = null
            var authError: String?

            val socket = server.accept()
            socket.use { client ->
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine().orEmpty()
                val queryPart = requestLine.split(" ").getOrNull(1)?.substringAfter("?", "").orEmpty()
                val params = parseQueryParams(queryPart)

                authError = params["error"]
                val stateBack = params["state"]
                if (stateBack == expectedState) {
                    authCode = params["code"]
                } else if (authError == null) {
                    authError = "State verification mismatch."
                }

                val html = if (!authCode.isNullOrBlank()) {
                    "<html><body style='background:#050508;color:#fff;font-family:sans-serif;text-align:center;padding-top:60px'><h2>VANIE Google Sync Connected</h2><p>You can return to VANIE now.</p></body></html>"
                } else {
                    "<html><body style='background:#050508;color:#f87171;font-family:sans-serif;text-align:center;padding-top:60px'><h2>Google Sign-In Incomplete</h2><p>Return to VANIE and try again.</p></body></html>"
                }
                OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8).use { out ->
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.toByteArray().size}\r\nConnection: close\r\n\r\n")
                    out.write(html)
                    out.flush()
                }
            }

            val finalCode = authCode ?: return GoogleAuthResult(
                ok = false,
                error = authError ?: "Authorization canceled."
            )
            exchangePkceCodeForToken(cleanClientId, finalCode, redirectUri, verifier)
        } catch (e: Exception) {
            GoogleAuthResult(ok = false, error = e.message ?: "Google browser sign-in failed.")
        } finally {
            try {
                server?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun exchangePkceCodeForToken(
        clientId: String,
        code: String,
        redirectUri: String,
        verifier: String
    ): GoogleAuthResult {
        val body = listOf(
            "client_id=" + enc(clientId),
            "code=" + enc(code),
            "code_verifier=" + enc(verifier),
            "redirect_uri=" + enc(redirectUri),
            "grant_type=authorization_code"
        ).joinToString("&")

        val res = transport.execute(
            url = "https://oauth2.googleapis.com/token",
            method = "POST",
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body = body
        )
        if (res.statusCode !in 200..299 || res.body.isBlank()) {
            return GoogleAuthResult(ok = false, error = res.error ?: "Token exchange failed (${res.statusCode}).")
        }
        return saveAndReturnTokenJson(res.body)
    }

    private fun refreshPkceAccessToken(clientId: String, refreshToken: String): GoogleAuthResult {
        val body = listOf(
            "client_id=" + enc(clientId),
            "refresh_token=" + enc(refreshToken),
            "grant_type=refresh_token"
        ).joinToString("&")
        val res = transport.execute(
            url = "https://oauth2.googleapis.com/token",
            method = "POST",
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body = body
        )
        if (res.statusCode !in 200..299 || res.body.isBlank()) {
            return GoogleAuthResult(ok = false, error = "Refresh token expired")
        }
        return saveAndReturnTokenJson(res.body)
    }

    private fun saveAndReturnTokenJson(jsonStr: String): GoogleAuthResult {
        return try {
            val obj = JsonParser.parseString(jsonStr).asJsonObject
            val accessToken = obj.get("access_token")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val refreshToken = obj.get("refresh_token")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val expiresIn = obj.get("expires_in")?.takeIf { !it.isJsonNull }?.asLong ?: 3600L
            if (accessToken.isBlank()) {
                return GoogleAuthResult(ok = false, error = "Empty access token from Google.")
            }
            val edit = prefs.edit()
                .putString(KEY_PKCE_ACCESS_TOKEN, accessToken)
                .putLong(KEY_PKCE_EXPIRES_AT_MS, System.currentTimeMillis() + expiresIn * 1000L)
            if (refreshToken.isNotBlank()) {
                edit.putString(KEY_PKCE_REFRESH_TOKEN, refreshToken)
            }
            edit.apply()
            GoogleAuthResult(ok = true, accessToken = accessToken)
        } catch (e: Exception) {
            GoogleAuthResult(ok = false, error = e.message ?: "Invalid OAuth token response")
        }
    }

    fun signOutAll(onComplete: () -> Unit = {}) {
        prefs.edit()
            .remove(KEY_LINKED_EMAIL)
            .remove(KEY_PKCE_ACCESS_TOKEN)
            .remove(KEY_PKCE_REFRESH_TOKEN)
            .remove(KEY_PKCE_EXPIRES_AT_MS)
            .apply()
        try {
            buildPlayServicesSignInClient().signOut().addOnCompleteListener { onComplete() }
        } catch (_: Exception) {
            onComplete()
        }
    }

    companion object {
        private const val PREFS_NAME = "vanie_google_auth_v1"
        private const val KEY_CUSTOM_CLIENT_ID = "custom_oauth_client_id"
        private const val KEY_LINKED_EMAIL = "linked_google_email"
        private const val KEY_PKCE_ACCESS_TOKEN = "pkce_access_token"
        private const val KEY_PKCE_REFRESH_TOKEN = "pkce_refresh_token"
        private const val KEY_PKCE_EXPIRES_AT_MS = "pkce_expires_at_ms"

        const val SCOPE_BIRTHDAY = "https://www.googleapis.com/auth/user.birthday.read"
        const val SCOPE_ADDRESSES = "https://www.googleapis.com/auth/user.addresses.read"
        const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

        val BASIC_SCOPES = listOf(
            "https://www.googleapis.com/auth/userinfo.profile",
            "https://www.googleapis.com/auth/userinfo.email"
        )

        val ALL_SCOPES = listOf(
            "openid",
            "profile",
            "email",
            SCOPE_BIRTHDAY,
            SCOPE_ADDRESSES,
            SCOPE_DRIVE_APPDATA
        )

        fun deriveFriendlyNameFromEmail(email: String): String {
            val local = email.substringBefore('@').trim()
            if (local.isBlank()) return "Friend"
            val parts = local.split('.', '_', '-', '+')
                .map { segment -> segment.replace(Regex("""\d+$"""), "").trim() }
                .filter { it.isNotBlank() }
            if (parts.isEmpty()) return "Friend"
            return parts.take(2).joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
        }

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun computeS256CodeChallenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        fun parseQueryParams(query: String): Map<String, String> {
            val out = mutableMapOf<String, String>()
            query.split("&").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                    val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    out[k] = v
                }
            }
            return out
        }

        @Suppress("DEPRECATION")
        fun readSigningSha1(context: Context): String {
            return try {
                val pm = context.packageManager
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    PackageManager.GET_SIGNATURES
                }
                val info = pm.getPackageInfo(context.packageName, flags)
                val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val sInfo = info.signingInfo
                    (sInfo?.apkContentsSigners ?: sInfo?.signingCertificateHistory)?.firstOrNull()?.toByteArray()
                } else {
                    info.signatures?.firstOrNull()?.toByteArray()
                } ?: return "unknown"
                val md = MessageDigest.getInstance("SHA-1").digest(sigBytes)
                md.joinToString(":") { b -> "%02X".format(Locale.US, b) }
            } catch (_: Exception) {
                "unknown"
            }
        }

        private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
    }
}
