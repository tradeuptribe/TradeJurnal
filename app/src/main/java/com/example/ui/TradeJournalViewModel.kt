package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CsvTradeDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.SheetConnectionConfig
import com.example.data.local.StorageMode
import com.example.data.local.TradeDatabase
import com.example.data.local.TradeEntity
import com.example.data.sheets.AuthResult
import com.example.data.sheets.GoogleAuthManager
import com.example.data.sheets.GoogleSheetsClient
import com.example.data.sheets.OAuthMethod
import com.example.data.sheets.SheetApiException
import com.example.model.SyncStatus
import com.example.model.TradeEntry
import com.example.model.TradeField
import com.example.voice.VoiceAction
import com.example.voice.VoiceCommandManager
import com.example.voice.VoiceCommandParser
import com.example.voice.VoiceProfileStoreState
import com.example.voice.VoiceTarget
import com.example.voice.VoiceTrainingRepository
import com.example.voice.VoiceUiState
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class WorkspaceTab {
  EDITOR,
  DASHBOARD,
  TABLE,
}

data class TradebookUiState(
  val trades: List<TradeEntry> = emptyList(),
  val selectedIndex: Int = 0,
  val activeTab: WorkspaceTab = WorkspaceTab.EDITOR,
  val sheetConfig: SheetConnectionConfig = SheetConnectionConfig(),
  val syncStatus: SyncStatus = SyncStatus.Disconnected,
  val isGoogleAuthorized: Boolean = false,
  val connectedEmail: String? = null,
  val customOAuthClientId: String = "",
  val authMethod: OAuthMethod = OAuthMethod.NONE,
  val showConnectionDialog: Boolean = false,
  val showVoiceHelpDialog: Boolean = false,
  val lastVoiceFeedback: String? = null,
) {
  val currentTrade: TradeEntry?
    get() = trades.getOrNull(selectedIndex)

  val dirtyCount: Int
    get() = trades.count { it.isDirty }
}

class TradeJournalViewModel(application: Application) : AndroidViewModel(application) {

  private val tradeDao = TradeDatabase.getInstance(application).tradeDao()
  private val prefs = PreferencesRepository(application)
  private val csvDb = CsvTradeDatabase(application)
  private val csvSyncMutex = Mutex()
  private val voiceTrainingRepo = VoiceTrainingRepository(application)
  private val authManager = GoogleAuthManager(application)
  private val sheetsClient = GoogleSheetsClient()

  private val _selectedIndex = MutableStateFlow(0)
  private val _activeTab = MutableStateFlow(WorkspaceTab.EDITOR)
  private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Disconnected)
  private val _isGoogleAuthorized = MutableStateFlow(false)
  private val _connectedEmail = MutableStateFlow<String?>(null)
  private val _customOAuthClientId = MutableStateFlow("")
  private val _authMethod = MutableStateFlow(OAuthMethod.NONE)
  private val _showConnectionDialog = MutableStateFlow(false)
  private val _showVoiceHelpDialog = MutableStateFlow(false)
  private val _showVoiceTrainingDialog = MutableStateFlow(false)
  val showVoiceTrainingDialog: StateFlow<Boolean> = _showVoiceTrainingDialog.asStateFlow()
  private val _lastVoiceFeedback = MutableStateFlow<String?>(null)
  private val _pendingAuthResolution = MutableStateFlow<IntentSender?>(null)
  val pendingAuthResolution: StateFlow<IntentSender?> = _pendingAuthResolution.asStateFlow()

  val voiceProfileStore: StateFlow<VoiceProfileStoreState> =
    voiceTrainingRepo.storeFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = VoiceProfileStoreState(),
    )

  private var pendingActionAfterAuth: (suspend (String) -> Unit)? = null

  private val voiceManager =
    VoiceCommandManager(application) { transcript, alternatives, target ->
      handleVoiceTranscript(transcript, alternatives, target)
    }

  val voiceState: StateFlow<VoiceUiState> = voiceManager.state

  private val tradesFlow = tradeDao.observeAllTrades()

  private val baseStateFlow =
    combine(
      tradesFlow,
      _selectedIndex,
      _activeTab,
      prefs.configFlow,
      _syncStatus,
    ) { entities, selIdx, tab, config, status ->
      val domainTrades = entities.map { it.toDomain() }
      val safeIdx =
        if (domainTrades.isEmpty()) 0 else selIdx.coerceIn(0, domainTrades.lastIndex)
      TradebookUiState(
        trades = domainTrades,
        selectedIndex = safeIdx,
        activeTab = tab,
        sheetConfig = config,
        syncStatus = status,
      )
    }

  val uiState: StateFlow<TradebookUiState> =
    combine(
        baseStateFlow,
        _isGoogleAuthorized,
        _connectedEmail,
        _customOAuthClientId,
        _authMethod,
        _showConnectionDialog,
        _showVoiceHelpDialog,
        _lastVoiceFeedback,
      ) { args ->
        val base = args[0] as TradebookUiState
        val authorized = args[1] as Boolean
        val email = args[2] as String?
        val customClientId = args[3] as String
        val authMethod = args[4] as OAuthMethod
        val showConn = args[5] as Boolean
        val showHelp = args[6] as Boolean
        val feedback = args[7] as String?
        base.copy(
          isGoogleAuthorized = authorized,
          connectedEmail = email,
          customOAuthClientId = customClientId,
          authMethod = authMethod,
          showConnectionDialog = showConn,
          showVoiceHelpDialog = showHelp,
          lastVoiceFeedback = feedback,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TradebookUiState(),
      )

  init {
    viewModelScope.launch {
      val config = prefs.configFlow.first()
      voiceManager.setContinuousMode(config.continuousVoiceEnabled)

      var currentTrades = tradeDao.getAllTrades()
      if (config.storageMode == StorageMode.OFFLINE_CSV && config.csvUri.isNotBlank()) {
        csvDb.readTrades(config.csvUri).onSuccess { csvTrades ->
          if (csvTrades.isNotEmpty()) {
            tradeDao.deleteAll()
            tradeDao.insertAll(csvTrades.map { TradeEntity.fromDomain(it) })
            currentTrades = tradeDao.getAllTrades()
          }
        }
      }

      if (currentTrades.isEmpty()) {
        val initial = TradeEntry.createNewTrade(nextTradeNumber = 1)
        tradeDao.insertTrade(TradeEntity.fromDomain(initial))
        _selectedIndex.value = 0
        if (config.storageMode == StorageMode.OFFLINE_CSV && config.csvUri.isNotBlank()) {
          flushToCsvDatabase(config, showSuccess = false)
        }
      } else {
        _selectedIndex.value = currentTrades.lastIndex
      }

      val restored = authManager.restoreSession()
      _customOAuthClientId.value = restored.customClientId
      _authMethod.value = restored.authMethod
      if (!restored.accountEmail.isNullOrBlank()) {
        _connectedEmail.value = restored.accountEmail
      }
      if (!restored.accessToken.isNullOrBlank()) {
        _isGoogleAuthorized.value = true
      }

      if (config.storageMode == StorageMode.OFFLINE_CSV && config.csvUri.isNotBlank()) {
        _syncStatus.value = SyncStatus.Idle
      } else if (config.spreadsheetId.isNotBlank() || !restored.accessToken.isNullOrBlank()) {
        _syncStatus.value =
          if (currentTrades.any { it.isDirty }) SyncStatus.PendingChanges else SyncStatus.Idle
      }
    }
  }

  fun setActiveTab(tab: WorkspaceTab) {
    _activeTab.value = tab
  }

  fun selectTrade(index: Int) {
    val size = uiState.value.trades.size
    if (size > 0) {
      _selectedIndex.value = index.coerceIn(0, size - 1)
    }
  }

  fun goToPreviousTrade() {
    val current = _selectedIndex.value
    if (current > 0) {
      _selectedIndex.value = current - 1
    }
  }

  fun goToNextTrade(activity: Activity? = null) {
    val trades = uiState.value.trades
    val current = _selectedIndex.value
    if (current < trades.lastIndex) {
      _selectedIndex.value = current + 1
    } else {
      createNewTrade(activity = activity)
    }
  }

  fun createNewTrade(activity: Activity? = null) {
    viewModelScope.launch {
      val currentList = tradeDao.getAllTrades().map { it.toDomain() }
      val maxTradeNo =
        currentList.mapNotNull { it.tradeNo.trim().toIntOrNull() }.maxOrNull() ?: currentList.size
      val nextNo = maxOf(maxTradeNo + 1, currentList.size + 1)
      val newEntry = TradeEntry.createNewTrade(nextTradeNumber = nextNo)
      val insertedId = tradeDao.insertTrade(TradeEntity.fromDomain(newEntry))
      val updatedList = tradeDao.getAllTrades()
      val newIndex = updatedList.indexOfFirst { it.localId == insertedId }.takeIf { it >= 0 }
        ?: updatedList.lastIndex
      _selectedIndex.value = newIndex
      _lastVoiceFeedback.value = "New trade row #$nextNo ready"
      markPendingOrDisconnected()

      // Persist new row immediately to active CSV database or Google Sheet
      val config = prefs.configFlow.first()
      if (config.storageMode == StorageMode.OFFLINE_CSV) {
        flushToCsvDatabase(config, showSuccess = true)
      } else {
        val freshToken = authManager.getCachedTokenIfFresh()
        if (freshToken != null && config.spreadsheetId.isNotBlank()) {
          appendSingleTradeToSheet(freshToken, config, insertedId, newEntry.copy(localId = insertedId))
        } else if (activity != null && config.spreadsheetId.isNotBlank()) {
          // Silently check if token can be refreshed without interrupting flow
          when (val auth = authManager.authorizeSheetsAccess(activity)) {
            is AuthResult.Authorized -> {
              _isGoogleAuthorized.value = true
              appendSingleTradeToSheet(
                auth.accessToken,
                config,
                insertedId,
                newEntry.copy(localId = insertedId),
              )
            }
            else -> Unit
          }
        }
      }
    }
  }

  fun updateCurrentField(field: TradeField, value: String) {
    val current = uiState.value.currentTrade ?: return
    val updated = current.withField(field, value)
    viewModelScope.launch {
      tradeDao.updateTrade(TradeEntity.fromDomain(updated))
      val config = prefs.configFlow.first()
      if (config.storageMode == StorageMode.OFFLINE_CSV) {
        flushToCsvDatabase(config, showSuccess = false)
      } else {
        markPendingOrDisconnected()
      }
    }
  }

  fun toggleVoiceListening(focusedField: TradeField? = null) {
    val state = voiceState.value
    if (state.isListening && state.focusedField == focusedField) {
      voiceManager.stopListening()
    } else {
      voiceManager.startListening(focusedField)
    }
  }

  fun stopVoiceListening() {
    voiceManager.stopListening()
  }

  fun consumeSystemSpeechFallback() {
    voiceManager.consumeSystemFallbackTarget()
  }

  fun onSystemSpeechResult(alternatives: List<String>, target: VoiceTarget) {
    voiceManager.handleExternalSpeechResults(alternatives, target)
  }

  fun submitVoiceCommandText(commandText: String) {
    val cleaned = commandText.trim()
    if (cleaned.isBlank()) return
    voiceManager.clearError()
    handleVoiceTranscript(cleaned, listOf(cleaned), VoiceTarget.Command)
  }

  fun setContinuousVoiceMode(enabled: Boolean) {
    voiceManager.setContinuousMode(enabled)
    viewModelScope.launch { prefs.setContinuousVoice(enabled) }
  }

  fun setShowConnectionDialog(show: Boolean) {
    _showConnectionDialog.value = show
  }

  fun setShowVoiceHelpDialog(show: Boolean) {
    _showVoiceHelpDialog.value = show
  }

  fun setShowVoiceTrainingDialog(show: Boolean) {
    _showVoiceTrainingDialog.value = show
  }

  fun startVoiceTrainingForField(field: TradeField) {
    val state = voiceState.value
    if (state.isListening && (state.activeTarget as? VoiceTarget.TrainField)?.field == field) {
      voiceManager.stopListening()
    } else {
      voiceManager.startListeningForTarget(VoiceTarget.TrainField(field))
    }
  }

  fun startVoiceTrainingForAction(action: VoiceAction) {
    val state = voiceState.value
    if (state.isListening && (state.activeTarget as? VoiceTarget.TrainAction)?.action == action) {
      voiceManager.stopListening()
    } else {
      voiceManager.startListeningForTarget(VoiceTarget.TrainAction(action))
    }
  }

  fun selectVoiceProfile(profileId: String) {
    viewModelScope.launch { voiceTrainingRepo.switchProfile(profileId) }
  }

  fun createVoiceProfile(userName: String) {
    viewModelScope.launch { voiceTrainingRepo.selectOrCreateProfile(userName) }
  }

  fun addManualFieldAlias(field: TradeField, phrase: String) {
    viewModelScope.launch {
      voiceTrainingRepo.learnFieldAlias(field, listOf(phrase))
      _lastVoiceFeedback.value = "Trained \"$phrase\" → ${field.columnHeader}"
    }
  }

  fun removeFieldAlias(alias: String) {
    viewModelScope.launch { voiceTrainingRepo.removeFieldAlias(alias) }
  }

  fun removeActionAlias(alias: String) {
    viewModelScope.launch { voiceTrainingRepo.removeActionAlias(alias) }
  }

  fun resetActiveVoiceProfile() {
    viewModelScope.launch {
      voiceTrainingRepo.resetActiveProfile()
      _lastVoiceFeedback.value = "Reset voice profile aliases"
    }
  }

  fun clearAuthResolution() {
    _pendingAuthResolution.value = null
  }

  fun saveCustomOAuthClientId(clientId: String) {
    viewModelScope.launch {
      authManager.saveCustomClientId(clientId)
      _customOAuthClientId.value = clientId.trim()
    }
  }

  fun switchToGoogleSheetsMode() {
    viewModelScope.launch {
      prefs.setStorageMode(StorageMode.GOOGLE_SHEETS)
      markPendingOrDisconnected()
    }
  }

  fun createQuickOfflineCsv() {
    viewModelScope.launch {
      _syncStatus.value = SyncStatus.Syncing("Creating offline CSV database...")
      val currentTrades = tradeDao.getAllTrades().map { it.toDomain() }
      csvDb.createOrUseAppLocalCsv(currentTrades).fold(
        onSuccess = { handle ->
          prefs.saveCsvConnection(
            csvUri = handle.uriString,
            displayName = handle.displayName,
            isAppPrivate = handle.isAppPrivate,
          )
          // Write current trades so the file contains the latest state
          val updatedConfig = prefs.configFlow.first()
          flushToCsvDatabase(updatedConfig, showSuccess = true)
          _lastVoiceFeedback.value = "Offline CSV database active (${handle.displayName})"
        },
        onFailure = { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Failed to create offline CSV file.")
        },
      )
    }
  }

  fun createCsvAtUri(uri: Uri) {
    viewModelScope.launch {
      _syncStatus.value = SyncStatus.Syncing("Creating CSV file...")
      csvDb.takePersistablePermission(uri)
      val displayName = csvDb.resolveDisplayName(uri)
      val uriString = uri.toString()
      val trades = tradeDao.getAllTrades().map { it.toDomain() }
      csvDb.writeTrades(uriString, trades).fold(
        onSuccess = { count ->
          prefs.saveCsvConnection(
            csvUri = uriString,
            displayName = displayName,
            isAppPrivate = false,
          )
          markTradesSyncedInRoom(trades)
          val stamp = currentTimeStamp()
          prefs.saveLastSyncTimestamp(stamp)
          _syncStatus.value = SyncStatus.Success("Created $displayName ($count row(s))", stamp)
          _lastVoiceFeedback.value = "CSV database saved: $displayName"
        },
        onFailure = { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Unable to write CSV file.")
        },
      )
    }
  }

  fun openExistingCsvAtUri(uri: Uri) {
    viewModelScope.launch {
      _syncStatus.value = SyncStatus.Syncing("Loading CSV database...")
      csvDb.takePersistablePermission(uri)
      val displayName = csvDb.resolveDisplayName(uri)
      val uriString = uri.toString()
      csvDb.readTrades(uriString).fold(
        onSuccess = { csvTrades ->
          prefs.saveCsvConnection(
            csvUri = uriString,
            displayName = displayName,
            isAppPrivate = false,
          )
          if (csvTrades.isNotEmpty()) {
            val localBefore = tradeDao.getAllTrades().map { it.toDomain() }
            val unsyncedDrafts =
              localBefore.filter { it.sheetRowIndex == null && hasMeaningfulUserInput(it) }
            tradeDao.deleteAll()
            tradeDao.insertAll(csvTrades.map { TradeEntity.fromDomain(it) })
            if (unsyncedDrafts.isNotEmpty()) {
              tradeDao.insertAll(unsyncedDrafts.map { TradeEntity.fromDomain(it.copy(localId = 0L)) })
            }
            val merged = tradeDao.getAllTrades().map { it.toDomain() }
            _selectedIndex.value = merged.lastIndex.coerceAtLeast(0)
            if (unsyncedDrafts.isNotEmpty()) {
              csvDb.writeTrades(uriString, merged)
              markTradesSyncedInRoom(merged)
            }
            val stamp = currentTimeStamp()
            prefs.saveLastSyncTimestamp(stamp)
            _syncStatus.value =
              SyncStatus.Success("Loaded ${merged.size} row(s) from $displayName", stamp)
            _lastVoiceFeedback.value = "Loaded ${merged.size} trade(s) from $displayName"
          } else {
            val existingLocal = tradeDao.getAllTrades().map { it.toDomain() }
            csvDb.writeTrades(uriString, existingLocal)
            markTradesSyncedInRoom(existingLocal)
            val stamp = currentTimeStamp()
            prefs.saveLastSyncTimestamp(stamp)
            _syncStatus.value =
              SyncStatus.Success("Initialized $displayName (${existingLocal.size} row(s))", stamp)
          }
        },
        onFailure = { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Failed to read selected CSV file.")
        },
      )
    }
  }

  fun saveToOfflineCsv() {
    viewModelScope.launch {
      var config = prefs.configFlow.first()
      if (config.csvUri.isBlank()) {
        val currentTrades = tradeDao.getAllTrades().map { it.toDomain() }
        val handle = csvDb.createOrUseAppLocalCsv(currentTrades).getOrElse { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Failed to create offline CSV file.")
          return@launch
        }
        prefs.saveCsvConnection(
          csvUri = handle.uriString,
          displayName = handle.displayName,
          isAppPrivate = handle.isAppPrivate,
        )
        config = prefs.configFlow.first()
      } else if (config.storageMode != StorageMode.OFFLINE_CSV) {
        prefs.setStorageMode(StorageMode.OFFLINE_CSV)
        config = prefs.configFlow.first()
      }
      flushToCsvDatabase(config, showSuccess = true)
    }
  }

  fun reloadFromOfflineCsv() {
    viewModelScope.launch {
      val config = prefs.configFlow.first()
      if (config.csvUri.isBlank()) {
        createQuickOfflineCsv()
        return@launch
      }
      _syncStatus.value = SyncStatus.Syncing("Reloading ${config.csvDisplayName}...")
      csvDb.readTrades(config.csvUri).fold(
        onSuccess = { csvTrades ->
          if (csvTrades.isNotEmpty()) {
            tradeDao.deleteAll()
            tradeDao.insertAll(csvTrades.map { TradeEntity.fromDomain(it) })
            _selectedIndex.value = csvTrades.lastIndex.coerceAtLeast(0)
          }
          val stamp = currentTimeStamp()
          prefs.saveLastSyncTimestamp(stamp)
          _syncStatus.value =
            SyncStatus.Success("Loaded ${csvTrades.size} row(s) from ${config.csvDisplayName}", stamp)
        },
        onFailure = { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Failed to reload ${config.csvDisplayName}.")
        },
      )
    }
  }

  private suspend fun flushToCsvDatabase(
    config: SheetConnectionConfig,
    showSuccess: Boolean,
  ) {
    csvSyncMutex.withLock {
      var activeUri = config.csvUri
      var displayName = config.csvDisplayName
      if (activeUri.isBlank()) {
        val initial = tradeDao.getAllTrades().map { it.toDomain() }
        val handle =
          csvDb.createOrUseAppLocalCsv(initial).getOrElse { err ->
            _syncStatus.value =
              SyncStatus.Error(err.localizedMessage ?: "Failed to initialize offline CSV file.")
            return
          }
        prefs.saveCsvConnection(handle.uriString, handle.displayName, handle.isAppPrivate)
        activeUri = handle.uriString
        displayName = handle.displayName
      }

      val allTrades = tradeDao.getAllTrades().map { it.toDomain() }
      csvDb.writeTrades(activeUri, allTrades).fold(
        onSuccess = { count ->
          markTradesSyncedInRoom(allTrades)
          val stamp = currentTimeStamp()
          prefs.saveLastSyncTimestamp(stamp)
          _syncStatus.value =
            if (showSuccess) {
              SyncStatus.Success("Saved $count row(s) to $displayName", stamp)
            } else {
              SyncStatus.Idle
            }
        },
        onFailure = { err ->
          _syncStatus.value =
            SyncStatus.Error(err.localizedMessage ?: "Failed to write to $displayName.")
        },
      )
    }
  }

  private suspend fun markTradesSyncedInRoom(trades: List<TradeEntry>) {
    trades.forEachIndexed { idx, trade ->
      val expectedRow = idx + 2
      if (trade.isDirty || trade.sheetRowIndex != expectedRow) {
        tradeDao.updateTrade(
          TradeEntity.fromDomain(trade.copy(sheetRowIndex = expectedRow, isDirty = false))
        )
      }
    }
  }

  fun connectWithBrowserOAuth(
    activity: Activity,
    customClientId: String? = null,
    customSheetInput: String? = null,
  ) {
    viewModelScope.launch {
      _syncStatus.value = SyncStatus.Syncing("Opening browser for Google OAuth 2.0 (PKCE)...")
      if (!customClientId.isNullOrBlank()) {
        authManager.saveCustomClientId(customClientId)
        _customOAuthClientId.value = customClientId.trim()
      }
      val targetId =
        customSheetInput?.takeIf { it.isNotBlank() }?.let {
          GoogleSheetsClient.extractSpreadsheetIdFromInput(it)
        }
      when (val auth = authManager.authorizeWithPkceBrowser(activity, customClientId)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = auth.authMethod
          _connectedEmail.value = auth.accountEmail ?: _connectedEmail.value
          performInitialConnectAndSync(auth.accessToken, targetId)
        }
        is AuthResult.NeedsResolution -> {
          _pendingAuthResolution.value = auth.intentSender
        }
        is AuthResult.Failed -> {
          _syncStatus.value = SyncStatus.Error(auth.message)
          if (auth.isRegistrationError) _showConnectionDialog.value = true
        }
      }
    }
  }

  fun connectAndPullFromGoogleSheets(
    activity: Activity,
    customSheetInput: String? = null,
    customClientId: String? = null,
  ) {
    viewModelScope.launch {
      _syncStatus.value = SyncStatus.Syncing("Authorizing Google Sheets access...")
      if (!customClientId.isNullOrBlank()) {
        authManager.saveCustomClientId(customClientId)
        _customOAuthClientId.value = customClientId.trim()
      }
      if (authManager.getCachedEmail() == null) {
        authManager.signInWithGoogle(activity).onSuccess { email ->
          _connectedEmail.value = email
        }
      }

      val targetId =
        customSheetInput?.takeIf { it.isNotBlank() }?.let {
          GoogleSheetsClient.extractSpreadsheetIdFromInput(it)
        }

      pendingActionAfterAuth = { token ->
        performInitialConnectAndSync(token, targetId)
      }

      when (val auth = authManager.authorizeSheetsAccess(activity)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = auth.authMethod
          _connectedEmail.value = auth.accountEmail ?: _connectedEmail.value
          pendingActionAfterAuth = null
          performInitialConnectAndSync(auth.accessToken, targetId)
        }
        is AuthResult.NeedsResolution -> {
          _pendingAuthResolution.value = auth.intentSender
        }
        is AuthResult.Failed -> {
          pendingActionAfterAuth = null
          _syncStatus.value = SyncStatus.Error(auth.message)
          if (auth.isRegistrationError) {
            _showConnectionDialog.value = true
          }
        }
      }
    }
  }

  fun switchGoogleAccount(activity: Activity) {
    viewModelScope.launch {
      authManager.signOut(activity)
      _isGoogleAuthorized.value = false
      _authMethod.value = OAuthMethod.NONE
      _connectedEmail.value = null
      prefs.clearSpreadsheetConnection()
      connectAndPullFromGoogleSheets(activity)
    }
  }

  fun onAuthorizationIntentResult(activity: Activity, data: Intent?) {
    clearAuthResolution()
    viewModelScope.launch {
      when (val auth = authManager.handleAuthorizationIntentResult(activity, data)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = auth.authMethod
          _connectedEmail.value = auth.accountEmail ?: _connectedEmail.value
          val action = pendingActionAfterAuth
          pendingActionAfterAuth = null
          if (action != null) {
            action(auth.accessToken)
          } else {
            uploadToGoogleSheet(activity)
          }
        }
        is AuthResult.NeedsResolution -> {
          _pendingAuthResolution.value = auth.intentSender
        }
        is AuthResult.Failed -> {
          pendingActionAfterAuth = null
          _syncStatus.value = SyncStatus.Error(auth.message)
          if (auth.isRegistrationError) {
            _showConnectionDialog.value = true
          }
        }
      }
    }
  }

  fun uploadToGoogleSheet(activity: Activity? = null) {
    viewModelScope.launch {
      val currentConfig = prefs.configFlow.first()
      if (currentConfig.storageMode == StorageMode.OFFLINE_CSV) {
        _syncStatus.value = SyncStatus.Syncing("Saving to ${currentConfig.csvDisplayName}...")
        flushToCsvDatabase(currentConfig, showSuccess = true)
        return@launch
      }

      _syncStatus.value = SyncStatus.Syncing("Uploading trades to ${TradeEntry.DEFAULT_SHEET_NAME}...")

      val cachedToken = authManager.getCachedTokenIfFresh()
      if (cachedToken != null) {
        performUploadWithToken(cachedToken)
        return@launch
      }

      // Attempt silent OAuth refresh using stored refresh token before prompting UI
      when (val silentRefresh = authManager.refreshAccessToken(activity)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = silentRefresh.authMethod
          performUploadWithToken(silentRefresh.accessToken)
          return@launch
        }
        is AuthResult.NeedsResolution -> {
          pendingActionAfterAuth = { token -> performUploadWithToken(token) }
          _pendingAuthResolution.value = silentRefresh.intentSender
          return@launch
        }
        is AuthResult.Failed -> Unit
      }

      if (activity == null) {
        _syncStatus.value =
          SyncStatus.Error("Connect Google Sheets or switch to Offline CSV to save trades.")
        _showConnectionDialog.value = true
        return@launch
      }

      pendingActionAfterAuth = { token -> performUploadWithToken(token) }
      when (val auth = authManager.authorizeSheetsAccess(activity)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = auth.authMethod
          pendingActionAfterAuth = null
          performUploadWithToken(auth.accessToken)
        }
        is AuthResult.NeedsResolution -> {
          _pendingAuthResolution.value = auth.intentSender
        }
        is AuthResult.Failed -> {
          pendingActionAfterAuth = null
          _syncStatus.value = SyncStatus.Error(auth.message)
          if (auth.isRegistrationError) {
            _showConnectionDialog.value = true
          }
        }
      }
    }
  }

  fun pullFromGoogleSheet(activity: Activity? = null) {
    viewModelScope.launch {
      val currentConfig = prefs.configFlow.first()
      if (currentConfig.storageMode == StorageMode.OFFLINE_CSV) {
        reloadFromOfflineCsv()
        return@launch
      }
      if (activity == null) {
        _showConnectionDialog.value = true
        return@launch
      }
      _syncStatus.value = SyncStatus.Syncing("Refreshing from ${TradeEntry.DEFAULT_SHEET_NAME}...")
      pendingActionAfterAuth = { token ->
        val config = prefs.configFlow.first()
        performInitialConnectAndSync(token, config.spreadsheetId.ifBlank { null })
      }
      when (val auth = authManager.authorizeSheetsAccess(activity)) {
        is AuthResult.Authorized -> {
          _isGoogleAuthorized.value = true
          _authMethod.value = auth.authMethod
          pendingActionAfterAuth = null
          val config = prefs.configFlow.first()
          performInitialConnectAndSync(auth.accessToken, config.spreadsheetId.ifBlank { null })
        }
        is AuthResult.NeedsResolution -> {
          _pendingAuthResolution.value = auth.intentSender
        }
        is AuthResult.Failed -> {
          pendingActionAfterAuth = null
          _syncStatus.value = SyncStatus.Error(auth.message)
          if (auth.isRegistrationError) {
            _showConnectionDialog.value = true
          }
        }
      }
    }
  }

  private suspend fun performInitialConnectAndSync(
    token: String,
    preferredId: String?,
    allowRetryOn401: Boolean = true,
  ) {
    try {
      if (_connectedEmail.value.isNullOrBlank()) {
        sheetsClient.fetchSignedInEmail(token)?.let { email ->
          _connectedEmail.value = email
          authManager.updateStoredAccountEmail(email)
        }
      }
      val config = prefs.configFlow.first()
      val resolved =
        sheetsClient.findOrCreateSpreadsheet(
          accessToken = token,
          spreadsheetName = TradeEntry.DEFAULT_SHEET_NAME,
          preferredSpreadsheetId = preferredId ?: config.spreadsheetId.ifBlank { null },
        )
      prefs.saveSpreadsheetConnection(
        spreadsheetId = resolved.spreadsheetId,
        spreadsheetName = resolved.title,
        sheetTabTitle = resolved.sheetTabTitle,
      )

      // Push any local dirty trades first if they have real content, or pull remote sheet rows
      val localBeforePull = tradeDao.getAllTrades().map { it.toDomain() }
      val remoteTrades =
        sheetsClient.readAllTrades(token, resolved.spreadsheetId, resolved.sheetTabTitle)

      if (remoteTrades.isNotEmpty()) {
        // Merge: preserve unsynced local trades that aren't yet on the sheet
        val unsyncedLocal =
          localBeforePull.filter { it.sheetRowIndex == null && hasMeaningfulUserInput(it) }
        tradeDao.deleteAll()
        val insertedRemoteIds =
          tradeDao.insertAll(remoteTrades.map { TradeEntity.fromDomain(it) })
        if (unsyncedLocal.isNotEmpty()) {
          tradeDao.insertAll(unsyncedLocal.map { TradeEntity.fromDomain(it.copy(localId = 0L)) })
        }
        val finalCount = insertedRemoteIds.size + unsyncedLocal.size
        _selectedIndex.value = (finalCount - 1).coerceAtLeast(0)

        if (unsyncedLocal.isNotEmpty()) {
          performUploadWithToken(token)
          return
        }
      } else if (localBeforePull.any { hasMeaningfulUserInput(it) }) {
        performUploadWithToken(token)
        return
      }

      val nowStamp = currentTimeStamp()
      prefs.saveLastSyncTimestamp(nowStamp)
      val statusMsg =
        if (resolved.createdNew) {
          "Created ${resolved.title} in Google Sheets"
        } else {
          "Connected to ${resolved.title} (${remoteTrades.size} rows)"
        }
      _syncStatus.value = SyncStatus.Success(statusMsg, nowStamp)
    } catch (e: SheetApiException) {
      if (e.statusCode == 401 && allowRetryOn401) {
        authManager.invalidateAccessToken()
        val refreshed = authManager.refreshAccessToken(null)
        if (refreshed is AuthResult.Authorized) {
          performInitialConnectAndSync(refreshed.accessToken, preferredId, allowRetryOn401 = false)
          return
        }
      }
      authManager.clearCachedToken()
      _isGoogleAuthorized.value = false
      _syncStatus.value = SyncStatus.Error(e.localizedMessage ?: "Failed to connect to Google Sheet.")
    } catch (e: Exception) {
      authManager.clearCachedToken()
      _syncStatus.value = SyncStatus.Error(e.localizedMessage ?: "Failed to connect to Google Sheet.")
    }
  }

  private suspend fun performUploadWithToken(
    token: String,
    allowRetryOn401: Boolean = true,
  ) {
    try {
      val config = prefs.configFlow.first()
      val resolved =
        sheetsClient.findOrCreateSpreadsheet(
          accessToken = token,
          spreadsheetName = TradeEntry.DEFAULT_SHEET_NAME,
          preferredSpreadsheetId = config.spreadsheetId.ifBlank { null },
        )
      prefs.saveSpreadsheetConnection(
        spreadsheetId = resolved.spreadsheetId,
        spreadsheetName = resolved.title,
        sheetTabTitle = resolved.sheetTabTitle,
      )

      val allTrades = tradeDao.getAllTrades().map { it.toDomain() }
      val currentTrade = allTrades.getOrNull(_selectedIndex.value)
      val tradesToSync =
        allTrades.filter { it.isDirty || it.sheetRowIndex == null || it.localId == currentTrade?.localId }

      var syncedCount = 0
      for (trade in tradesToSync) {
        val rowIdx = trade.sheetRowIndex
        if (rowIdx == null) {
          val newRowIdx =
            sheetsClient.appendTrade(
              accessToken = token,
              spreadsheetId = resolved.spreadsheetId,
              sheetTabTitle = resolved.sheetTabTitle,
              trade = trade,
            )
          tradeDao.updateTrade(
            TradeEntity.fromDomain(trade.copy(sheetRowIndex = newRowIdx, isDirty = false))
          )
        } else {
          sheetsClient.updateTradeRow(
            accessToken = token,
            spreadsheetId = resolved.spreadsheetId,
            sheetTabTitle = resolved.sheetTabTitle,
            sheetRowIndex = rowIdx,
            trade = trade,
          )
          tradeDao.updateTrade(TradeEntity.fromDomain(trade.copy(isDirty = false)))
        }
        syncedCount++
      }

      val nowStamp = currentTimeStamp()
      prefs.saveLastSyncTimestamp(nowStamp)
      _syncStatus.value =
        SyncStatus.Success(
          message = "Synced $syncedCount trade(s) to ${resolved.title}",
          timestamp = nowStamp,
        )
    } catch (e: SheetApiException) {
      if (e.statusCode == 401 && allowRetryOn401) {
        authManager.invalidateAccessToken()
        val refreshed = authManager.refreshAccessToken(null)
        if (refreshed is AuthResult.Authorized) {
          performUploadWithToken(refreshed.accessToken, allowRetryOn401 = false)
          return
        }
      }
      authManager.clearCachedToken()
      _isGoogleAuthorized.value = false
      _syncStatus.value =
        SyncStatus.Error(e.localizedMessage ?: "Upload failed. Check connection and try again.")
    } catch (e: Exception) {
      authManager.clearCachedToken()
      _syncStatus.value =
        SyncStatus.Error(e.localizedMessage ?: "Upload failed. Check connection and try again.")
    }
  }

  private suspend fun appendSingleTradeToSheet(
    token: String,
    config: SheetConnectionConfig,
    localId: Long,
    trade: TradeEntry,
  ) {
    try {
      _syncStatus.value = SyncStatus.Syncing("Adding new row in ${config.spreadsheetName}...")
      val rowIdx =
        sheetsClient.appendTrade(
          accessToken = token,
          spreadsheetId = config.spreadsheetId,
          sheetTabTitle = config.sheetTabTitle,
          trade = trade,
        )
      tradeDao.updateTrade(
        TradeEntity.fromDomain(trade.copy(localId = localId, sheetRowIndex = rowIdx, isDirty = false))
      )
      val nowStamp = currentTimeStamp()
      prefs.saveLastSyncTimestamp(nowStamp)
      _syncStatus.value =
        SyncStatus.Success("Row #$rowIdx added to ${config.spreadsheetName}", nowStamp)
    } catch (e: Exception) {
      _syncStatus.value = SyncStatus.PendingChanges
    }
  }

  internal fun handleVoiceTranscript(
    transcript: String,
    alternatives: List<String>,
    target: VoiceTarget,
  ) {
    when (target) {
      is VoiceTarget.TrainField -> {
        viewModelScope.launch {
          val samples = (listOf(transcript) + alternatives).distinct()
          voiceTrainingRepo.learnFieldAlias(target.field, samples)
          val learnedLabel = VoiceTrainingRepository.cleanSpokenAlias(transcript)
          _lastVoiceFeedback.value =
            "Trained \"$learnedLabel\" → ${target.field.columnHeader}"
        }
        return
      }
      is VoiceTarget.TrainAction -> {
        viewModelScope.launch {
          val samples = (listOf(transcript) + alternatives).distinct()
          voiceTrainingRepo.learnActionAlias(target.action, samples)
          val learnedLabel = VoiceTrainingRepository.cleanSpokenAlias(transcript)
          _lastVoiceFeedback.value = "Trained \"$learnedLabel\" → ${target.action.name}"
        }
        return
      }
      is VoiceTarget.Command,
      is VoiceTarget.FieldDictation -> Unit
    }

    val focusedField = (target as? VoiceTarget.FieldDictation)?.field
    val activeProfile = voiceProfileStore.value.activeProfile
    val candidates = (listOf(transcript) + alternatives).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val parsed =
      candidates
        .map { candidate -> VoiceCommandParser.parse(candidate, focusedField, activeProfile) }
        .maxByOrNull { result ->
          (result.fieldUpdates.size * 2) + (if (result.action != VoiceAction.NONE) 1 else 0)
        } ?: VoiceCommandParser.parse(transcript, focusedField, activeProfile)

    voiceManager.setMatchedKeywords(parsed.matchedKeywords)

    if (parsed.action == VoiceAction.NONE && parsed.fieldUpdates.isEmpty()) {
      _lastVoiceFeedback.value =
        "Heard \"$transcript\" — no matching field (say e.g. \"Enter entry price 25600\")"
      return
    }

    viewModelScope.launch {
      val shouldUpload = parsed.action == VoiceAction.UPLOAD

      when (parsed.action) {
        VoiceAction.NEW_TRADE -> {
          val currentList = tradeDao.getAllTrades().map { it.toDomain() }
          val maxTradeNo =
            currentList.mapNotNull { it.tradeNo.trim().toIntOrNull() }.maxOrNull()
              ?: currentList.size
          val nextNo = maxOf(maxTradeNo + 1, currentList.size + 1)
          var newEntry = TradeEntry.createNewTrade(nextTradeNumber = nextNo)
          for (update in parsed.fieldUpdates) {
            newEntry = applyParsedUpdate(newEntry, update.field, update.value, update.append)
          }
          val insertedId = tradeDao.insertTrade(TradeEntity.fromDomain(newEntry))
          val updatedList = tradeDao.getAllTrades()
          _selectedIndex.value =
            updatedList.indexOfFirst { it.localId == insertedId }.takeIf { it >= 0 }
              ?: updatedList.lastIndex
          _lastVoiceFeedback.value = "Created Trade #$nextNo"
          markPendingOrDisconnected()

          val config = prefs.configFlow.first()
          if (config.storageMode == StorageMode.OFFLINE_CSV) {
            flushToCsvDatabase(config, showSuccess = true)
          } else {
            val freshToken = authManager.getCachedTokenIfFresh()
            if (freshToken != null && config.spreadsheetId.isNotBlank()) {
              appendSingleTradeToSheet(
                freshToken,
                config,
                insertedId,
                newEntry.copy(localId = insertedId),
              )
            }
          }
          return@launch
        }
        VoiceAction.NEXT_TRADE -> {
          val trades = tradeDao.getAllTrades().map { it.toDomain() }
          if (_selectedIndex.value < trades.lastIndex) {
            _selectedIndex.value = _selectedIndex.value + 1
            _lastVoiceFeedback.value = "Moved to next trade"
          } else {
            val nextNo =
              (trades.mapNotNull { it.tradeNo.trim().toIntOrNull() }.maxOrNull() ?: trades.size) + 1
            val newEntry = TradeEntry.createNewTrade(nextTradeNumber = nextNo)
            val insertedId = tradeDao.insertTrade(TradeEntity.fromDomain(newEntry))
            val updatedList = tradeDao.getAllTrades()
            _selectedIndex.value =
              updatedList.indexOfFirst { it.localId == insertedId }.takeIf { it >= 0 }
                ?: updatedList.lastIndex
            _lastVoiceFeedback.value = "Opened new trade #$nextNo"
          }
        }
        VoiceAction.PREVIOUS_TRADE -> {
          if (_selectedIndex.value > 0) {
            _selectedIndex.value = _selectedIndex.value - 1
            _lastVoiceFeedback.value = "Moved to previous trade"
          }
        }
        VoiceAction.UPLOAD,
        VoiceAction.NONE -> Unit
      }

      if (parsed.fieldUpdates.isNotEmpty()) {
        var allTrades = tradeDao.getAllTrades().map { it.toDomain() }
        if (allTrades.isEmpty()) {
          val initial = TradeEntry.createNewTrade(nextTradeNumber = 1)
          tradeDao.insertTrade(TradeEntity.fromDomain(initial))
          allTrades = tradeDao.getAllTrades().map { it.toDomain() }
          _selectedIndex.value = 0
        }
        val safeIdx = _selectedIndex.value.coerceIn(0, allTrades.lastIndex)
        val active = allTrades[safeIdx]
        var updated: TradeEntry = active
        for (upd in parsed.fieldUpdates) {
          updated = applyParsedUpdate(updated, upd.field, upd.value, upd.append)
        }
        tradeDao.updateTrade(TradeEntity.fromDomain(updated))
        _lastVoiceFeedback.value =
          "Updated: ${parsed.fieldUpdates.joinToString(", ") { "${it.field.columnHeader}=${it.value}" }}"

        val config = prefs.configFlow.first()
        if (config.storageMode == StorageMode.OFFLINE_CSV) {
          if (!shouldUpload) {
            flushToCsvDatabase(config, showSuccess = false)
          }
        } else {
          markPendingOrDisconnected()
          // Also sync updated row directly to Google Sheet if already connected & authorized
          if (!shouldUpload) {
            val freshToken = authManager.getCachedTokenIfFresh()
            if (freshToken != null && config.spreadsheetId.isNotBlank()) {
              performUploadWithToken(freshToken)
            }
          }
        }
      }

      if (shouldUpload) {
        val config = prefs.configFlow.first()
        if (config.storageMode == StorageMode.OFFLINE_CSV) {
          flushToCsvDatabase(config, showSuccess = true)
        } else {
          val freshToken = authManager.getCachedTokenIfFresh()
          if (freshToken != null) {
            performUploadWithToken(freshToken)
          } else {
            _syncStatus.value =
              SyncStatus.Error("Tap 'Upload', Connect Google Sheets, or use Offline CSV to save.")
          }
        }
      }
    }
  }

  private fun applyParsedUpdate(
    entry: TradeEntry,
    field: TradeField,
    value: String,
    append: Boolean,
  ): TradeEntry {
    if (!append) return entry.withField(field, value)
    val existing = entry.getField(field).trim()
    val combined = if (existing.isEmpty()) value else "$existing $value"
    return entry.withField(field, combined)
  }

  private suspend fun markPendingOrDisconnected() {
    val config = prefs.configFlow.first()
    _syncStatus.value =
      when {
        config.storageMode == StorageMode.OFFLINE_CSV && config.csvUri.isNotBlank() ->
          SyncStatus.Idle
        config.spreadsheetId.isNotBlank() || _isGoogleAuthorized.value ->
          SyncStatus.PendingChanges
        else -> SyncStatus.Disconnected
      }
  }

  private fun hasMeaningfulUserInput(entry: TradeEntry): Boolean {
    return entry.entryPrice.isNotBlank() ||
      entry.exitPrice.isNotBlank() ||
      entry.stopLoss.isNotBlank() ||
      entry.target.isNotBlank() ||
      entry.positionSize.isNotBlank() ||
      entry.context.isNotBlank() ||
      entry.tradeReview.isNotBlank()
  }

  private fun currentTimeStamp(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US))

  override fun onCleared() {
    super.onCleared()
    voiceManager.release()
  }
}
