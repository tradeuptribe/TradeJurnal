package com.example.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.TradeField
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.voiceTrainingDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "tradebook_voice_profiles")

data class UserVoiceProfile(
  val profileId: String = "default",
  val userName: String = "Default Trader",
  val fieldAliases: Map<String, TradeField> = emptyMap(),
  val actionAliases: Map<String, VoiceAction> = emptyMap(),
  val instrumentAliases: Map<String, String> = emptyMap(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
) {
  val trainedFieldCount: Int
    get() = fieldAliases.values.toSet().size

  fun aliasesForField(field: TradeField): List<String> =
    fieldAliases.entries.filter { it.value == field }.map { it.key }

  fun aliasesForAction(action: VoiceAction): List<String> =
    actionAliases.entries.filter { it.value == action }.map { it.key }
}

data class VoiceProfileStoreState(
  val activeProfileId: String = "default",
  val profiles: List<UserVoiceProfile> = listOf(UserVoiceProfile()),
) {
  val activeProfile: UserVoiceProfile
    get() = profiles.firstOrNull { it.profileId == activeProfileId } ?: profiles.first()
}

class VoiceTrainingRepository(private val context: Context) {
  private object Keys {
    val STORE_JSON = stringPreferencesKey("voice_profiles_json")
  }

  val storeFlow: Flow<VoiceProfileStoreState> =
    context.voiceTrainingDataStore.data.map { prefs ->
      val raw = prefs[Keys.STORE_JSON].orEmpty()
      if (raw.isBlank()) VoiceProfileStoreState() else deserializeStore(raw)
    }

  suspend fun selectOrCreateProfile(userName: String) {
    val cleanName = userName.trim().ifBlank { "Trader" }
    val slug =
      cleanName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank {
        "trader_${System.currentTimeMillis()}"
      }
    updateStore { current ->
      val existing =
        current.profiles.firstOrNull {
          it.profileId == slug || it.userName.equals(cleanName, ignoreCase = true)
        }
      if (existing != null) {
        current.copy(activeProfileId = existing.profileId)
      } else {
        val created = UserVoiceProfile(profileId = slug, userName = cleanName)
        current.copy(activeProfileId = created.profileId, profiles = current.profiles + created)
      }
    }
  }

  suspend fun switchProfile(profileId: String) {
    updateStore { current ->
      if (current.profiles.any { it.profileId == profileId }) {
        current.copy(activeProfileId = profileId)
      } else current
    }
  }

  suspend fun learnFieldAlias(field: TradeField, spokenPhrases: List<String>) {
    val cleaned =
      spokenPhrases
        .map { cleanSpokenAlias(it) }
        .filter { it.isNotBlank() && it.length >= 2 }
        .distinct()
    if (cleaned.isEmpty()) return

    updateActiveProfile { profile ->
      val updatedMap = profile.fieldAliases.toMutableMap()
      cleaned.forEach { alias ->
        updatedMap[alias] = field
        // If the user said "enter <phrase>", also learn the bare "<phrase>" and vice versa
        if (alias.startsWith("enter ")) {
          val bare = alias.removePrefix("enter ").trim()
          if (bare.length >= 2) updatedMap[bare] = field
        }
      }
      profile.copy(fieldAliases = updatedMap, updatedAtMillis = System.currentTimeMillis())
    }
  }

  suspend fun learnActionAlias(action: VoiceAction, spokenPhrases: List<String>) {
    val cleaned =
      spokenPhrases
        .map { cleanSpokenAlias(it) }
        .filter { it.isNotBlank() && it.length >= 2 }
        .distinct()
    if (cleaned.isEmpty()) return

    updateActiveProfile { profile ->
      val updatedMap = profile.actionAliases.toMutableMap()
      cleaned.forEach { alias -> updatedMap[alias] = action }
      profile.copy(actionAliases = updatedMap, updatedAtMillis = System.currentTimeMillis())
    }
  }

  suspend fun removeFieldAlias(alias: String) {
    updateActiveProfile { profile ->
      profile.copy(
        fieldAliases = profile.fieldAliases - alias,
        updatedAtMillis = System.currentTimeMillis(),
      )
    }
  }

  suspend fun removeActionAlias(alias: String) {
    updateActiveProfile { profile ->
      profile.copy(
        actionAliases = profile.actionAliases - alias,
        updatedAtMillis = System.currentTimeMillis(),
      )
    }
  }

  suspend fun resetActiveProfile() {
    updateActiveProfile { profile ->
      profile.copy(
        fieldAliases = emptyMap(),
        actionAliases = emptyMap(),
        instrumentAliases = emptyMap(),
        updatedAtMillis = System.currentTimeMillis(),
      )
    }
  }

  private suspend fun updateActiveProfile(transform: (UserVoiceProfile) -> UserVoiceProfile) {
    updateStore { current ->
      val updatedList =
        current.profiles.map { profile ->
          if (profile.profileId == current.activeProfileId) transform(profile) else profile
        }
      current.copy(profiles = updatedList)
    }
  }

  private suspend fun updateStore(transform: (VoiceProfileStoreState) -> VoiceProfileStoreState) {
    context.voiceTrainingDataStore.edit { prefs ->
      val raw = prefs[Keys.STORE_JSON].orEmpty()
      val current = if (raw.isBlank()) VoiceProfileStoreState() else deserializeStore(raw)
      val next = transform(current)
      prefs[Keys.STORE_JSON] = serializeStore(next)
    }
  }

  companion object {
    fun cleanSpokenAlias(raw: String): String {
      return raw
        .lowercase(Locale.ENGLISH)
        .replace(Regex("[,.:;!?]+"), " ")
        // Strip trailing example numbers if user spoke e.g. "Enter entry price 25600" while training
        .replace(Regex("\\s+-?\\d+(?:\\.\\d+)?$"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    }

    private fun serializeStore(store: VoiceProfileStoreState): String {
      val root = JSONObject()
      root.put("activeProfileId", store.activeProfileId)
      val arr = JSONArray()
      store.profiles.forEach { p ->
        val obj = JSONObject()
        obj.put("profileId", p.profileId)
        obj.put("userName", p.userName)
        obj.put("updatedAtMillis", p.updatedAtMillis)
        obj.put(
          "fieldAliases",
          JSONObject().apply { p.fieldAliases.forEach { (k, v) -> put(k, v.name) } },
        )
        obj.put(
          "actionAliases",
          JSONObject().apply { p.actionAliases.forEach { (k, v) -> put(k, v.name) } },
        )
        obj.put(
          "instrumentAliases",
          JSONObject().apply { p.instrumentAliases.forEach { (k, v) -> put(k, v) } },
        )
        arr.put(obj)
      }
      root.put("profiles", arr)
      return root.toString()
    }

    private fun deserializeStore(raw: String): VoiceProfileStoreState {
      return try {
        val root = JSONObject(raw)
        val activeId = root.optString("activeProfileId", "default")
        val arr = root.optJSONArray("profiles") ?: return VoiceProfileStoreState()
        val list = mutableListOf<UserVoiceProfile>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("profileId", "default")
          val name = obj.optString("userName", "Default Trader")
          val updated = obj.optLong("updatedAtMillis", System.currentTimeMillis())

          val fieldMap = mutableMapOf<String, TradeField>()
          val fJson = obj.optJSONObject("fieldAliases")
          fJson?.keys()?.forEach { k ->
            val fieldName = fJson.optString(k)
            TradeField.entries.firstOrNull { it.name == fieldName }?.let { fieldMap[k] = it }
          }

          val actionMap = mutableMapOf<String, VoiceAction>()
          val aJson = obj.optJSONObject("actionAliases")
          aJson?.keys()?.forEach { k ->
            val actName = aJson.optString(k)
            VoiceAction.entries.firstOrNull { it.name == actName }?.let { actionMap[k] = it }
          }

          val instMap = mutableMapOf<String, String>()
          val iJson = obj.optJSONObject("instrumentAliases")
          iJson?.keys()?.forEach { k -> instMap[k] = iJson.optString(k) }

          list.add(
            UserVoiceProfile(
              profileId = id,
              userName = name,
              fieldAliases = fieldMap,
              actionAliases = actionMap,
              instrumentAliases = instMap,
              updatedAtMillis = updated,
            )
          )
        }
        if (list.isEmpty()) VoiceProfileStoreState()
        else VoiceProfileStoreState(activeProfileId = activeId, profiles = list)
      } catch (_: Exception) {
        VoiceProfileStoreState()
      }
    }
  }
}
