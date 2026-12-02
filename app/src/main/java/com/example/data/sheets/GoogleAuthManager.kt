package com.example.data.sheets

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.MutableContextWrapper
import android.net.Uri
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.example.R
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed class AuthResult {
  data class Authorized(
    val accessToken: String,
    val accountEmail: String? = null,
    val authMethod: OAuthMethod = OAuthMethod.PLAY_SERVICES,
  ) : AuthResult()

  data class NeedsResolution(val intentSender: IntentSender) : AuthResult()

  data class Failed(
    val message: String,
    val isRegistrationError: Boolean = false,
  ) : AuthResult()
}

data class RestoredAuthSession(
  val accessToken: String? = null,
  val accountEmail: String? = null,
  val authMethod: OAuthMethod = OAuthMethod.NONE,
  val customClientId: String = "",
)

class GoogleAuthManager(private val context: Context) {

  private val credentialStore = OAuthCredentialStore(context)
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(25, TimeUnit.SECONDS)
      .build()

  @Volatile private var cachedSession: StoredOAuthSession = StoredOAuthSession()

  companion object {
    const val GCP_PROJECT_ID = "gen-lang-client-0421199902"
    const val DEBUG_SHA1 = "89:A4:62:9B:B9:68:75:23:81:E4:A9:8B:D8:97:A6:F5:E4:D0:62:9B"
    const val SCOPE_SHEETS = "https://www.googleapis.com/auth/spreadsheets"
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"

    val REQUIRED_SCOPES: List<Scope> =
      listOf(Scope(SCOPE_SHEETS), Scope(SCOPE_DRIVE_READONLY))

    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"
    private const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val DEFAULT_PLAY_TTL_MS = 50 * 60 * 1000L
  }

  suspend fun restoreSession(): RestoredAuthSession {
    val stored = credentialStore.readSession()
    cachedSession = stored

    if (stored.hasFreshAccessToken()) {
      return RestoredAuthSession(
        accessToken = stored.accessToken,
        accountEmail = stored.accountEmail.ifBlank { null },
        authMethod = stored.authMethod,
        customClientId = stored.customClientId,
      )
    }

    if (stored.hasRefreshToken()) {
      val refreshed = refreshUsingStoredToken(stored)
      if (refreshed is AuthResult.Authorized) {
        return RestoredAuthSession(
          accessToken = refreshed.accessToken,
          accountEmail = refreshed.accountEmail,
          authMethod = refreshed.authMethod,
          customClientId = cachedSession.customClientId,
        )
      }
    }

    return RestoredAuthSession(
      accessToken = null,
      accountEmail = stored.accountEmail.ifBlank { null },
      authMethod = stored.authMethod,
      customClientId = stored.customClientId,
    )
  }

  fun getCachedTokenIfFresh(): String? {
    val current = cachedSession
    return if (current.hasFreshAccessToken()) current.accessToken else null
  }

  fun getCachedEmail(): String? = cachedSession.accountEmail.ifBlank { null }

  fun getCustomClientId(): String = cachedSession.customClientId

  suspend fun saveCustomClientId(clientId: String) {
    val clean = clientId.trim()
    credentialStore.saveCustomClientId(clean)
    cachedSession = cachedSession.copy(customClientId = clean)
  }

  suspend fun invalidateAccessToken() {
    val updated = cachedSession.copy(accessToken = "", expiresAtMillis = 0L)
    cachedSession = updated
    credentialStore.saveSession(updated)
  }

  suspend fun clearCachedToken() {
    invalidateAccessToken()
  }

  suspend fun refreshAccessToken(activity: Activity?): AuthResult {
    val current = cachedSession.let { if (it.authMethod == OAuthMethod.NONE) credentialStore.readSession() else it }
    if (current.hasRefreshToken()) {
      val refreshed = refreshUsingStoredToken(current)
      if (refreshed is AuthResult.Authorized) return refreshed
    }
    if (activity != null && current.authMethod == OAuthMethod.PLAY_SERVICES) {
      return authorizeWithPlayServices(activity, forceRefresh = true)
    }
    if (activity != null && current.customClientId.isNotBlank()) {
      return authorizeWithPkceBrowser(activity, current.customClientId)
    }
    return AuthResult.Failed("OAuth session expired. Please reconnect Google Sheets.")
  }

  suspend fun signInWithGoogle(activity: Activity): Result<String> {
    return try {
      val serverClientId = context.getString(R.string.google_oauth_client_id)
      val nonce = generateSecureRandomBase64Url(32)
      val option = GetSignInWithGoogleOption.Builder(serverClientId).setNonce(nonce).build()
      val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
      val mutableContext = MutableContextWrapper(activity)
      val credentialManager = CredentialManager.create(mutableContext)
      val response = credentialManager.getCredential(mutableContext, request)
      val credential = response.credential
      if (
        credential is CustomCredential &&
          credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
        val email = googleCred.id
        cachedSession = cachedSession.copy(accountEmail = email)
        credentialStore.saveSession(cachedSession)
        Result.success(email)
      } else {
        Result.failure(IllegalStateException("Unexpected credential type received."))
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun signOut(activity: Activity?) {
    val tokenToRevoke = cachedSession.refreshToken.ifBlank { cachedSession.accessToken }
    if (tokenToRevoke.isNotBlank()) {
      revokeTokenBestEffort(tokenToRevoke)
    }
    cachedSession = StoredOAuthSession(customClientId = cachedSession.customClientId)
    credentialStore.clearTokensPreservingClientId()
    if (activity != null) {
      try {
        CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())
      } catch (_: Exception) {}
    }
  }

  suspend fun authorizeSheetsAccess(activity: Activity, forceRefresh: Boolean = false): AuthResult {
    val latestStored = credentialStore.readSession()
    if (latestStored.accessToken.isNotBlank() || latestStored.customClientId.isNotBlank()) {
      cachedSession = latestStored
    }

    if (!forceRefresh && cachedSession.hasFreshAccessToken()) {
      return AuthResult.Authorized(
        accessToken = cachedSession.accessToken,
        accountEmail = cachedSession.accountEmail.ifBlank { null },
        authMethod = cachedSession.authMethod,
      )
    }

    if (cachedSession.hasRefreshToken()) {
      val refreshed = refreshUsingStoredToken(cachedSession)
      if (refreshed is AuthResult.Authorized) return refreshed
    }

    // Prefer Play Services AuthorizationClient first unless user explicitly configured PKCE Desktop flow
    val playResult = authorizeWithPlayServices(activity, forceRefresh = forceRefresh)
    if (playResult is AuthResult.Authorized || playResult is AuthResult.NeedsResolution) {
      return playResult
    }

    // If Play Services failed with UNREGISTERED_ON_API_CONSOLE and user configured a custom OAuth
    // Desktop Client ID, seamlessly fall back to Browser PKCE OAuth 2.0
    if (
      playResult is AuthResult.Failed &&
        playResult.isRegistrationError &&
        cachedSession.customClientId.isNotBlank()
    ) {
      return authorizeWithPkceBrowser(activity, cachedSession.customClientId)
    }

    return playResult
  }

  suspend fun authorizeWithPlayServices(
    activity: Activity,
    forceRefresh: Boolean = false,
  ): AuthResult {
    if (!forceRefresh && cachedSession.hasFreshAccessToken()) {
      return AuthResult.Authorized(
        accessToken = cachedSession.accessToken,
        accountEmail = getCachedEmail(),
        authMethod = cachedSession.authMethod,
      )
    }

    return try {
      val builder = AuthorizationRequest.builder().setRequestedScopes(REQUIRED_SCOPES)
      getCachedEmail()?.let { email -> builder.setAccount(Account(email, "com.google")) }
      val result = Identity.getAuthorizationClient(activity).authorize(builder.build()).await()

      if (result.hasResolution()) {
        val pendingIntent = result.pendingIntent
        if (pendingIntent != null) {
          AuthResult.NeedsResolution(pendingIntent.intentSender)
        } else {
          AuthResult.Failed(
            "Google authorization requires user consent, but no consent prompt was provided."
          )
        }
      } else {
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
          saveAuthorizedToken(
            accessToken = token,
            refreshToken = cachedSession.refreshToken,
            expiresAtMillis = System.currentTimeMillis() + DEFAULT_PLAY_TTL_MS,
            email = getCachedEmail(),
            method = OAuthMethod.PLAY_SERVICES,
          )
          AuthResult.Authorized(token, getCachedEmail(), OAuthMethod.PLAY_SERVICES)
        } else {
          AuthResult.Failed("Google authorization succeeded without an access token.")
        }
      }
    } catch (e: ApiException) {
      formatApiExceptionResult(e)
    } catch (e: Exception) {
      AuthResult.Failed(e.localizedMessage ?: "Failed to authorize Google Sheets access.")
    }
  }

  suspend fun handleAuthorizationIntentResult(activity: Activity, data: Intent?): AuthResult {
    return try {
      val result =
        Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        saveAuthorizedToken(
          accessToken = token,
          refreshToken = cachedSession.refreshToken,
          expiresAtMillis = System.currentTimeMillis() + DEFAULT_PLAY_TTL_MS,
          email = getCachedEmail(),
          method = OAuthMethod.PLAY_SERVICES,
        )
        AuthResult.Authorized(token, getCachedEmail(), OAuthMethod.PLAY_SERVICES)
      } else {
        AuthResult.Failed("Google Sheets permission was not granted.")
      }
    } catch (e: ApiException) {
      formatApiExceptionResult(e)
    } catch (e: Exception) {
      AuthResult.Failed(e.localizedMessage ?: "Authorization cancelled or failed.")
    }
  }

  /**
   * Standard RFC 7636 OAuth 2.0 Authorization Code + PKCE (S256) flow using system browser &
   * localhost loopback redirect (RFC 8252). Works with a Google Cloud Desktop / Installed App
   * OAuth Client ID (no SHA-1 signing certificate required on the client).
   */
  suspend fun authorizeWithPkceBrowser(
    activity: Activity,
    clientIdInput: String? = null,
  ): AuthResult =
    withContext(Dispatchers.IO) {
      val clientId =
        clientIdInput?.trim()?.takeIf { it.isNotBlank() }
          ?: cachedSession.customClientId.takeIf { it.isNotBlank() }
          ?: return@withContext AuthResult.Failed(
            "Enter a Desktop OAuth 2.0 Client ID from GCP project $GCP_PROJECT_ID to use Browser PKCE sign-in, or register Android SHA-1 for native sign-in.",
            isRegistrationError = true,
          )

      credentialStore.saveCustomClientId(clientId)
      cachedSession = cachedSession.copy(customClientId = clientId)

      val codeVerifier = generateSecureRandomBase64Url(48)
      val codeChallenge = sha256Base64Url(codeVerifier)
      val state = generateSecureRandomBase64Url(24)

      var serverSocket: ServerSocket? = null
      try {
        serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        serverSocket.soTimeout = 120_000
        val port = serverSocket.localPort
        val redirectUri = "http://127.0.0.1:$port/oauth2callback"

        val authUri =
          Uri.parse(AUTH_URL)
            .buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "$SCOPE_SHEETS $SCOPE_DRIVE_READONLY")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        withContext(Dispatchers.Main) {
          val browserIntent =
            Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          activity.startActivity(browserIntent)
        }

        val params = acceptLoopbackCallback(serverSocket)
        val receivedError = params["error"]
        if (!receivedError.isNullOrBlank()) {
          return@withContext AuthResult.Failed("Google OAuth error: $receivedError")
        }

        val receivedState = params["state"]
        if (receivedState != state) {
          return@withContext AuthResult.Failed("OAuth state validation failed. Please try again.")
        }

        val code = params["code"]
        if (code.isNullOrBlank()) {
          return@withContext AuthResult.Failed("No authorization code returned from Google.")
        }

        exchangeAuthCodeForTokens(
          code = code,
          codeVerifier = codeVerifier,
          clientId = clientId,
          redirectUri = redirectUri,
        )
      } catch (e: Exception) {
        AuthResult.Failed(e.localizedMessage ?: "Browser OAuth 2.0 flow failed or timed out.")
      } finally {
        try {
          serverSocket?.close()
        } catch (_: Exception) {}
      }
    }

  private fun acceptLoopbackCallback(serverSocket: ServerSocket): Map<String, String> {
    serverSocket.accept().use { client ->
      val reader = BufferedReader(InputStreamReader(client.getInputStream()))
      val requestLine = reader.readLine().orEmpty()
      val queryParams = parseQueryFromRequestLine(requestLine)
      val ok = !queryParams["code"].isNullOrBlank()
      val html =
        if (ok) {
          "<html><body style='font-family:sans-serif;text-align:center;padding:40px;'>" +
            "<h2>TradeupTribe-Tradebook Connected</h2>" +
            "<p>Google Sheets authorization complete. You may close this tab and return to the app.</p>" +
            "</body></html>"
        } else {
          "<html><body style='font-family:sans-serif;text-align:center;padding:40px;'>" +
            "<h2>Authorization Incomplete</h2>" +
            "<p>Return to TradeupTribe-Tradebook for details.</p></body></html>"
        }
      val response =
        "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
          "Content-Length: ${html.toByteArray(StandardCharsets.UTF_8).size}\r\n" +
          "Connection: close\r\n\r\n$html"
      client.getOutputStream().write(response.toByteArray(StandardCharsets.UTF_8))
      client.getOutputStream().flush()
      return queryParams
    }
  }

  private fun parseQueryFromRequestLine(requestLine: String): Map<String, String> {
    val path = requestLine.split(" ").getOrNull(1) ?: return emptyMap()
    val qIdx = path.indexOf('?')
    if (qIdx < 0 || qIdx + 1 >= path.length) return emptyMap()
    val query = path.substring(qIdx + 1)
    return query
      .split("&")
      .mapNotNull { pair ->
        val eq = pair.indexOf('=')
        if (eq <= 0) null
        else {
          val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
          val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
          k to v
        }
      }
      .toMap()
  }

  private suspend fun exchangeAuthCodeForTokens(
    code: String,
    codeVerifier: String,
    clientId: String,
    redirectUri: String,
  ): AuthResult =
    withContext(Dispatchers.IO) {
      val body =
        FormBody.Builder()
          .add("code", code)
          .add("client_id", clientId)
          .add("code_verifier", codeVerifier)
          .add("redirect_uri", redirectUri)
          .add("grant_type", "authorization_code")
          .build()

      val request = Request.Builder().url(TOKEN_URL).post(body).build()
      httpClient.newCall(request).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
        if (!resp.isSuccessful) {
          val errDesc =
            json.optString("error_description").ifBlank { json.optString("error") }
          return@withContext AuthResult.Failed(
            errDesc.ifBlank { "Token exchange failed (${resp.code})" }
          )
        }
        val accessToken = json.optString("access_token")
        val refreshToken = json.optString("refresh_token")
        val expiresInSec = json.optLong("expires_in", 3600L)
        if (accessToken.isBlank()) {
          return@withContext AuthResult.Failed("OAuth response did not contain an access token.")
        }
        val expiresAt = System.currentTimeMillis() + (expiresInSec * 1000L)
        saveAuthorizedToken(
          accessToken = accessToken,
          refreshToken = refreshToken,
          expiresAtMillis = expiresAt,
          email = getCachedEmail(),
          method = OAuthMethod.PKCE_BROWSER,
        )
        AuthResult.Authorized(accessToken, getCachedEmail(), OAuthMethod.PKCE_BROWSER)
      }
    }

  private suspend fun refreshUsingStoredToken(session: StoredOAuthSession): AuthResult =
    withContext(Dispatchers.IO) {
      val clientId =
        session.customClientId.ifBlank { context.getString(R.string.google_oauth_client_id) }
      if (session.refreshToken.isBlank() || clientId.isBlank()) {
        return@withContext AuthResult.Failed("No refresh token available.")
      }
      try {
        val body =
          FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", session.refreshToken)
            .add("grant_type", "refresh_token")
            .build()
        val request = Request.Builder().url(TOKEN_URL).post(body).build()
        httpClient.newCall(request).execute().use { resp ->
          val raw = resp.body?.string().orEmpty()
          val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
          if (!resp.isSuccessful) {
            return@withContext AuthResult.Failed(
              json.optString("error_description").ifBlank { "Token refresh failed (${resp.code})" }
            )
          }
          val newAccessToken = json.optString("access_token")
          val expiresInSec = json.optLong("expires_in", 3600L)
          if (newAccessToken.isBlank()) {
            return@withContext AuthResult.Failed("Token refresh returned empty access token.")
          }
          val expiresAt = System.currentTimeMillis() + (expiresInSec * 1000L)
          saveAuthorizedToken(
            accessToken = newAccessToken,
            refreshToken = session.refreshToken,
            expiresAtMillis = expiresAt,
            email = session.accountEmail.ifBlank { null },
            method = OAuthMethod.PKCE_BROWSER,
          )
          AuthResult.Authorized(
            accessToken = newAccessToken,
            accountEmail = session.accountEmail.ifBlank { null },
            authMethod = OAuthMethod.PKCE_BROWSER,
          )
        }
      } catch (e: Exception) {
        AuthResult.Failed(e.localizedMessage ?: "Failed to refresh Google OAuth token.")
      }
    }

  private suspend fun revokeTokenBestEffort(token: String) =
    withContext(Dispatchers.IO) {
      try {
        val body = FormBody.Builder().add("token", token).build()
        val request = Request.Builder().url(REVOKE_URL).post(body).build()
        httpClient.newCall(request).execute().close()
      } catch (_: Exception) {}
    }

  private suspend fun saveAuthorizedToken(
    accessToken: String,
    refreshToken: String,
    expiresAtMillis: Long,
    email: String?,
    method: OAuthMethod,
  ) {
    val updated =
      cachedSession.copy(
        accessToken = accessToken,
        refreshToken = refreshToken.ifBlank { cachedSession.refreshToken },
        expiresAtMillis = expiresAtMillis,
        accountEmail = email ?: cachedSession.accountEmail,
        authMethod = method,
      )
    cachedSession = updated
    credentialStore.saveSession(updated)
  }

  suspend fun updateStoredAccountEmail(email: String) {
    if (email.isBlank()) return
    val updated = cachedSession.copy(accountEmail = email)
    cachedSession = updated
    credentialStore.saveSession(updated)
  }

  private fun formatApiExceptionResult(e: ApiException): AuthResult.Failed {
    val pkg = context.packageName
    return when (e.statusCode) {
      CommonStatusCodes.SIGN_IN_REQUIRED ->
        AuthResult.Failed("Please sign in with a Google account on this device first.")
      CommonStatusCodes.NETWORK_ERROR ->
        AuthResult.Failed("Network error while contacting Google Play Services.")
      CommonStatusCodes.INTERNAL_ERROR ->
        AuthResult.Failed(
          message =
            "UNREGISTERED_ON_API_CONSOLE (status 8): Register an Android OAuth Client ID in GCP project $GCP_PROJECT_ID for \"$pkg\" (SHA-1 $DEBUG_SHA1), or enter a Desktop OAuth Client ID for Browser PKCE sign-in.",
          isRegistrationError = true,
        )
      CommonStatusCodes.DEVELOPER_ERROR ->
        AuthResult.Failed(
          message =
            "OAuth client configuration mismatch (status 10): Verify Android OAuth Client for \"$pkg\" (SHA-1 $DEBUG_SHA1) in GCP project $GCP_PROJECT_ID.",
          isRegistrationError = true,
        )
      CommonStatusCodes.CANCELED ->
        AuthResult.Failed("Google authorization was cancelled.")
      else ->
        AuthResult.Failed("Google Auth error (${e.statusCode}): ${e.localizedMessage ?: "Unknown error"}")
    }
  }

  private fun generateSecureRandomBase64Url(byteLength: Int): String {
    val bytes = ByteArray(byteLength)
    SecureRandom().nextBytes(bytes)
    return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
  }

  private fun sha256Base64Url(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.US_ASCII))
    return Base64.encodeToString(digest, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
  }
}
