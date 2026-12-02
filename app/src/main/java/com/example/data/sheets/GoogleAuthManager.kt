package com.example.data.sheets

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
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
import kotlinx.coroutines.tasks.await

sealed class AuthResult {
  data class Authorized(val accessToken: String, val accountEmail: String? = null) : AuthResult()

  data class NeedsResolution(val intentSender: IntentSender) : AuthResult()

  data class Failed(val message: String) : AuthResult()
}

class GoogleAuthManager(private val context: Context) {

  private var cachedAccessToken: String? = null
  private var tokenAcquiredAtMillis: Long = 0L
  private var cachedEmail: String? = null

  companion object {
    val REQUIRED_SCOPES: List<Scope> =
      listOf(
        Scope("https://www.googleapis.com/auth/spreadsheets"),
        Scope("https://www.googleapis.com/auth/drive.readonly"),
      )

    // Access tokens last ~60 minutes; refresh proactively after 45 minutes.
    private const val TOKEN_TTL_MS = 45 * 60 * 1000L
  }

  fun getCachedTokenIfFresh(): String? {
    val token = cachedAccessToken ?: return null
    val age = System.currentTimeMillis() - tokenAcquiredAtMillis
    return if (age < TOKEN_TTL_MS) token else null
  }

  fun getCachedEmail(): String? = cachedEmail

  fun clearCachedToken() {
    cachedAccessToken = null
    tokenAcquiredAtMillis = 0L
  }

  suspend fun signInWithGoogle(activity: Activity): Result<String> {
    return try {
      val serverClientId = context.getString(R.string.google_oauth_client_id)
      val option = GetSignInWithGoogleOption.Builder(serverClientId).build()
      val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
      val credentialManager = CredentialManager.create(activity)
      val response = credentialManager.getCredential(activity, request)
      val credential = response.credential
      if (
        credential is CustomCredential &&
          credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
        cachedEmail = googleCred.id
        Result.success(googleCred.id)
      } else {
        Result.failure(IllegalStateException("Unexpected credential type received."))
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun signOut(activity: Activity) {
    clearCachedToken()
    cachedEmail = null
    try {
      CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())
    } catch (_: Exception) {}
  }

  suspend fun authorizeSheetsAccess(activity: Activity, forceRefresh: Boolean = false): AuthResult {
    if (!forceRefresh) {
      getCachedTokenIfFresh()?.let { token ->
        return AuthResult.Authorized(token, cachedEmail)
      }
    }

    return try {
      val authRequest =
        AuthorizationRequest.builder().setRequestedScopes(REQUIRED_SCOPES).build()
      val result = Identity.getAuthorizationClient(activity).authorize(authRequest).await()

      if (result.hasResolution()) {
        val pendingIntent = result.pendingIntent
        if (pendingIntent != null) {
          AuthResult.NeedsResolution(pendingIntent.intentSender)
        } else {
          AuthResult.Failed("Google authorization requires user consent, but no consent prompt was provided.")
        }
      } else {
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
          cachedAccessToken = token
          tokenAcquiredAtMillis = System.currentTimeMillis()
          AuthResult.Authorized(token, cachedEmail)
        } else {
          AuthResult.Failed("Google authorization succeeded without an access token.")
        }
      }
    } catch (e: ApiException) {
      AuthResult.Failed(formatApiException(e))
    } catch (e: Exception) {
      AuthResult.Failed(e.localizedMessage ?: "Failed to authorize Google Sheets access.")
    }
  }

  fun handleAuthorizationIntentResult(activity: Activity, data: Intent?): AuthResult {
    return try {
      val result =
        Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        cachedAccessToken = token
        tokenAcquiredAtMillis = System.currentTimeMillis()
        AuthResult.Authorized(token, cachedEmail)
      } else {
        AuthResult.Failed("Google Sheets permission was not granted.")
      }
    } catch (e: ApiException) {
      AuthResult.Failed(formatApiException(e))
    } catch (e: Exception) {
      AuthResult.Failed(e.localizedMessage ?: "Authorization cancelled or failed.")
    }
  }

  private fun formatApiException(e: ApiException): String {
    return when (e.statusCode) {
      CommonStatusCodes.SIGN_IN_REQUIRED ->
        "Please sign in with a Google account on this device first."
      CommonStatusCodes.NETWORK_ERROR -> "Network error while contacting Google Play Services."
      CommonStatusCodes.DEVELOPER_ERROR ->
        "OAuth client configuration mismatch (status 10). Verify Android OAuth SHA-1 or sign in."
      CommonStatusCodes.CANCELED -> "Google authorization was cancelled."
      else -> "Google Auth error (${e.statusCode}): ${e.localizedMessage ?: "Unknown error"}"
    }
  }
}
