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
  val storageMode: StorageMode = StorageMode.GOOGLE_SHEETS,
  val spreadsheetId: String = "",
  val spreadsheetName: String = TradeEntry.DEFAULT_SHEET_NAME,
  val sheetTabTitle: String = "Sheet1",
  val lastSyncTimestamp: String = "",
  val continuousVoiceEnabled: Boolean = false,
  val csvUri: String = "",
  val csvDisplayName: String = CsvTradeDatabase.DEFAULT_CSV_FILENAME,
  val csvIsAppPrivate: Boolean = true,
) {
  val activeDatabaseTitle: String
    get() =
      if (storageMode == StorageMode.OFFLINE_CSV) {
        csvDisplayName.ifBlank { CsvTradeDatabase.DEFAULT_CSV_FILENAME }
      } else {
        spreadsheetName.ifBlank { TradeEntry.DEFAULT_SHEET_NAME }
      }
}

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val STORAGE_MODE = stringPreferencesKey("storage_mode")
    val SPREADSHEET_ID = stringPreferencesKey("spreadsheet_id")
    val SPREADSHEET_NAME = stringPreferencesKey("spreadsheet_name")
    val SHEET_TAB_TITLE = stringPreferencesKey("sheet_tab_title")
    val LAST_SYNC_TIMESTAMP = stringPreferencesKey("last_sync_timestamp")
    val CONTINUOUS_VOICE = booleanPreferencesKey("continuous_voice")
    val CSV_URI = stringPreferencesKey("csv_uri")
    val CSV_DISPLAY_NAME = stringPreferencesKey("csv_display_name")
    val CSV_IS_APP_PRIVATE = booleanPreferencesKey("csv_is_app_private")
  }

  val configFlow: Flow<SheetConnectionConfig> =
    context.tradebookDataStore.data.map { prefs ->
      val modeName = prefs[Keys.STORAGE_MODE].orEmpty()
      val mode =
        StorageMode.entries.firstOrNull { it.name == modeName } ?: StorageMode.GOOGLE_SHEETS
      SheetConnectionConfig(
        storageMode = mode,
        spreadsheetId = prefs[Keys.SPREADSHEET_ID].orEmpty(),
        spreadsheetName =
          prefs[Keys.SPREADSHEET_NAME].orEmpty().ifBlank { TradeEntry.DEFAULT_SHEET_NAME },
        sheetTabTitle = prefs[Keys.SHEET_TAB_TITLE].orEmpty().ifBlank { "Sheet1" },
        lastSyncTimestamp = prefs[Keys.LAST_SYNC_TIMESTAMP].orEmpty(),
        continuousVoiceEnabled = prefs[Keys.CONTINUOUS_VOICE] ?: false,
        csvUri = prefs[Keys.CSV_URI].orEmpty(),
        csvDisplayName =
          prefs[Keys.CSV_DISPLAY_NAME].orEmpty().ifBlank { CsvTradeDatabase.DEFAULT_CSV_FILENAME },
        csvIsAppPrivate = prefs[Keys.CSV_IS_APP_PRIVATE] ?: true,
      )
    }

  suspend fun saveSpreadsheetConnection(
    spreadsheetId: String,
    spreadsheetName: String,
    sheetTabTitle: String,
  ) {
    context.tradebookDataStore.edit { prefs ->
      prefs[Keys.STORAGE_MODE] = StorageMode.GOOGLE_SHEETS.name
      prefs[Keys.SPREADSHEET_ID] = spreadsheetId
      prefs[Keys.SPREADSHEET_NAME] = spreadsheetName
      prefs[Keys.SHEET_TAB_TITLE] = sheetTabTitle
    }
  }

  suspend fun saveCsvConnection(
    csvUri: String,
    displayName: String,
    isAppPrivate: Boolean,
  ) {
    context.tradebookDataStore.edit { prefs ->
      prefs[Keys.STORAGE_MODE] = StorageMode.OFFLINE_CSV.name
      prefs[Keys.CSV_URI] = csvUri
      prefs[Keys.CSV_DISPLAY_NAME] = displayName
      prefs[Keys.CSV_IS_APP_PRIVATE] = isAppPrivate
    }
  }

  suspend fun setStorageMode(mode: StorageMode) {
    context.tradebookDataStore.edit { prefs -> prefs[Keys.STORAGE_MODE] = mode.name }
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
