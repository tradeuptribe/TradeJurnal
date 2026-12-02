package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.TradeEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tradebookDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "tradebook_prefs")

data class SheetConnectionConfig(
  val spreadsheetId: String = "",
  val spreadsheetName: String = TradeEntry.DEFAULT_SHEET_NAME,
  val sheetTabTitle: String = "Sheet1",
  val lastSyncTimestamp: String = "",
  val continuousVoiceEnabled: Boolean = false,
)

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val SPREADSHEET_ID = stringPreferencesKey("spreadsheet_id")
    val SPREADSHEET_NAME = stringPreferencesKey("spreadsheet_name")
    val SHEET_TAB_TITLE = stringPreferencesKey("sheet_tab_title")
    val LAST_SYNC_TIMESTAMP = stringPreferencesKey("last_sync_timestamp")
    val CONTINUOUS_VOICE = booleanPreferencesKey("continuous_voice")
  }

  val configFlow: Flow<SheetConnectionConfig> =
    context.tradebookDataStore.data.map { prefs ->
      SheetConnectionConfig(
        spreadsheetId = prefs[Keys.SPREADSHEET_ID].orEmpty(),
        spreadsheetName = prefs[Keys.SPREADSHEET_NAME].orEmpty().ifBlank { TradeEntry.DEFAULT_SHEET_NAME },
        sheetTabTitle = prefs[Keys.SHEET_TAB_TITLE].orEmpty().ifBlank { "Sheet1" },
        lastSyncTimestamp = prefs[Keys.LAST_SYNC_TIMESTAMP].orEmpty(),
        continuousVoiceEnabled = prefs[Keys.CONTINUOUS_VOICE] ?: false,
      )
    }

  suspend fun saveSpreadsheetConnection(
    spreadsheetId: String,
    spreadsheetName: String,
    sheetTabTitle: String,
  ) {
    context.tradebookDataStore.edit { prefs ->
      prefs[Keys.SPREADSHEET_ID] = spreadsheetId
      prefs[Keys.SPREADSHEET_NAME] = spreadsheetName
      prefs[Keys.SHEET_TAB_TITLE] = sheetTabTitle
    }
  }

  suspend fun saveLastSyncTimestamp(timestamp: String) {
    context.tradebookDataStore.edit { prefs -> prefs[Keys.LAST_SYNC_TIMESTAMP] = timestamp }
  }

  suspend fun setContinuousVoice(enabled: Boolean) {
    context.tradebookDataStore.edit { prefs -> prefs[Keys.CONTINUOUS_VOICE] = enabled }
  }

  suspend fun clearSpreadsheetConnection() {
    context.tradebookDataStore.edit { prefs ->
      prefs.remove(Keys.SPREADSHEET_ID)
      prefs.remove(Keys.SHEET_TAB_TITLE)
      prefs.remove(Keys.LAST_SYNC_TIMESTAMP)
    }
  }
}
