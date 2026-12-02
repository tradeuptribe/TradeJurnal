package com.example.data.sheets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.first

private val Context.oauthDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "tradebook_oauth_credentials")

enum class OAuthMethod {
  NONE,
  PLAY_SERVICES,
  PKCE_BROWSER,
}

data class StoredOAuthSession(
  val accessToken: String = "",
  val refreshToken: String = "",
  val expiresAtMillis: Long = 0L,
  val accountEmail: String = "",
  val authMethod: OAuthMethod = OAuthMethod.NONE,
  val customClientId: String = "",
) {
  fun hasFreshAccessToken(nowMillis: Long = System.currentTimeMillis()): Boolean {
    return accessToken.isNotBlank() && (expiresAtMillis == 0L || expiresAtMillis - nowMillis > 120_000L)
  }

  fun hasRefreshToken(): Boolean = refreshToken.isNotBlank()
}

class OAuthCredentialStore(private val context: Context) {

  private object Keys {
    val ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
    val REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
    val EXPIRES_AT = longPreferencesKey("expires_at_millis")
    val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
    val AUTH_METHOD = stringPreferencesKey("auth_method")
    val CUSTOM_CLIENT_ID = stringPreferencesKey("custom_client_id")
  }

  suspend fun readSession(): StoredOAuthSession {
    val prefs = context.oauthDataStore.data.first()
    val methodName = prefs[Keys.AUTH_METHOD].orEmpty()
    val method =
      OAuthMethod.entries.firstOrNull { it.name == methodName } ?: OAuthMethod.NONE
    return StoredOAuthSession(
      accessToken = decryptValue(prefs[Keys.ACCESS_TOKEN].orEmpty()),
      refreshToken = decryptValue(prefs[Keys.REFRESH_TOKEN].orEmpty()),
      expiresAtMillis = prefs[Keys.EXPIRES_AT] ?: 0L,
      accountEmail = prefs[Keys.ACCOUNT_EMAIL].orEmpty(),
      authMethod = method,
      customClientId = prefs[Keys.CUSTOM_CLIENT_ID].orEmpty(),
    )
  }

  suspend fun saveSession(session: StoredOAuthSession) {
    context.oauthDataStore.edit { prefs ->
      if (session.accessToken.isNotBlank()) {
        prefs[Keys.ACCESS_TOKEN] = encryptValue(session.accessToken)
      } else {
        prefs.remove(Keys.ACCESS_TOKEN)
      }
      if (session.refreshToken.isNotBlank()) {
        prefs[Keys.REFRESH_TOKEN] = encryptValue(session.refreshToken)
      } else {
        prefs.remove(Keys.REFRESH_TOKEN)
      }
      prefs[Keys.EXPIRES_AT] = session.expiresAtMillis
      prefs[Keys.ACCOUNT_EMAIL] = session.accountEmail
      prefs[Keys.AUTH_METHOD] = session.authMethod.name
      if (session.customClientId.isNotBlank()) {
        prefs[Keys.CUSTOM_CLIENT_ID] = session.customClientId.trim()
      }
    }
  }

  suspend fun saveCustomClientId(clientId: String) {
    context.oauthDataStore.edit { prefs ->
      val clean = clientId.trim()
      if (clean.isNotBlank()) {
        prefs[Keys.CUSTOM_CLIENT_ID] = clean
      } else {
        prefs.remove(Keys.CUSTOM_CLIENT_ID)
      }
    }
  }

  suspend fun clearTokensPreservingClientId() {
    context.oauthDataStore.edit { prefs ->
      prefs.remove(Keys.ACCESS_TOKEN)
      prefs.remove(Keys.REFRESH_TOKEN)
      prefs.remove(Keys.EXPIRES_AT)
      prefs.remove(Keys.ACCOUNT_EMAIL)
      prefs[Keys.AUTH_METHOD] = OAuthMethod.NONE.name
    }
  }

  private fun encryptValue(plainText: String): String {
    if (plainText.isEmpty()) return ""
    return try {
      val key = getOrCreateAesKey() ?: return "raw:$plainText"
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key)
      val iv = cipher.iv
      val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
      val combined = ByteArray(1 + iv.size + cipherBytes.size)
      combined[0] = iv.size.toByte()
      System.arraycopy(iv, 0, combined, 1, iv.size)
      System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
      "enc:" + Base64.encodeToString(combined, Base64.NO_WRAP)
    } catch (_: Exception) {
      "raw:$plainText"
    }
  }

  private fun decryptValue(stored: String): String {
    if (stored.isEmpty()) return ""
    if (stored.startsWith("raw:")) return stored.removePrefix("raw:")
    if (!stored.startsWith("enc:")) return stored
    return try {
      val key = getOrCreateAesKey() ?: return ""
      val combined = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
      val ivSize = combined[0].toInt() and 0xFF
      val iv = combined.copyOfRange(1, 1 + ivSize)
      val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
      String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    } catch (_: Exception) {
      ""
    }
  }

  private fun getOrCreateAesKey(): SecretKey? {
    return try {
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
      keyStore.load(null)
      val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
      if (existing != null) return existing

      val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
      val spec =
        KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
          )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
      keyGen.init(spec)
      keyGen.generateKey()
    } catch (_: Exception) {
      null
    }
  }

  companion object {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "tradebook_oauth_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
  }
}
