package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.TradeField
import com.example.ui.TradeJournalViewModel
import com.example.ui.WorkspaceTab
import com.example.ui.components.DashboardSection
import com.example.ui.components.GnomeHeaderBar
import com.example.ui.components.SheetConnectionDialog
import com.example.ui.components.SyncStatusBanner
import com.example.ui.components.TradeFormSection
import com.example.ui.components.TradeSwitcherStrip
import com.example.ui.components.TradeTableSection
import com.example.ui.components.VoiceCommandDock
import com.example.ui.components.VoiceCommandsDialog
import com.example.ui.components.VoiceTrainingDialog
import com.example.ui.theme.LocalGnomeColors
import com.example.voice.VoiceAction

@Composable
fun TradebookScreen(viewModel: TradeJournalViewModel = viewModel()) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
  val voiceProfileStore by viewModel.voiceProfileStore.collectAsStateWithLifecycle()
  val showVoiceTrainingDialog by viewModel.showVoiceTrainingDialog.collectAsStateWithLifecycle()
  val pendingAuthResolution by viewModel.pendingAuthResolution.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val activity = context as? Activity
  val gnomeColors = LocalGnomeColors.current

  var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  var pendingSystemSpeechTarget by remember {
    mutableStateOf<com.example.voice.VoiceTarget>(com.example.voice.VoiceTarget.Command)
  }

  val audioPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        pendingMicAction?.invoke()
      }
      pendingMicAction = null
    }

  val systemSpeechLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        val results =
          result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.toList().orEmpty()
        if (results.isNotEmpty()) {
          viewModel.onSystemSpeechResult(results, pendingSystemSpeechTarget)
        }
      }
    }

  val authResolutionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
      result ->
      if (activity != null) {
        viewModel.onAuthorizationIntentResult(activity, result.data)
      } else {
        viewModel.clearAuthResolution()
      }
    }

  LaunchedEffect(pendingAuthResolution) {
    val sender = pendingAuthResolution
    if (sender != null) {
      authResolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }
  }

  LaunchedEffect(voiceState.systemFallbackTarget) {
    val fallbackTarget = voiceState.systemFallbackTarget
    if (fallbackTarget != null) {
      viewModel.consumeSystemSpeechFallback()
      val speechIntent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
          )
          putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
          putExtra(RecognizerIntent.EXTRA_PROMPT, "Say e.g. \"Enter entry price 25600\"")
          putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
        }
      if (speechIntent.resolveActivity(context.packageManager) != null) {
        pendingSystemSpeechTarget = fallbackTarget
        try {
          systemSpeechLauncher.launch(speechIntent)
        } catch (_: Exception) {}
      }
    }
  }

  fun runWithAudioPermission(action: () -> Unit) {
    val hasPermission =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (hasPermission) {
      action()
    } else {
      pendingMicAction = action
      audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  // Handle back navigation on secondary tabs cleanly
  BackHandler(enabled = uiState.activeTab != WorkspaceTab.EDITOR) {
    viewModel.setActiveTab(WorkspaceTab.EDITOR)
  }

  Column(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
  ) {
    GnomeHeaderBar(
      sheetName = uiState.sheetConfig.spreadsheetName,
      isConnected = uiState.isGoogleAuthorized || uiState.sheetConfig.spreadsheetId.isNotBlank(),
      syncStatus = uiState.syncStatus,
      activeTab = uiState.activeTab,
      showTabSwitcher = true,
      onOpenConnectionDialog = { viewModel.setShowConnectionDialog(true) },
      onUploadClick = { viewModel.uploadToGoogleSheet(activity) },
      onSelectTab = { viewModel.setActiveTab(it) },
    )

    SyncStatusBanner(
      syncStatus = uiState.syncStatus,
      dirtyCount = uiState.dirtyCount,
      onConnectClick = {
        if (activity != null) {
          viewModel.connectAndPullFromGoogleSheets(activity)
        } else {
          viewModel.setShowConnectionDialog(true)
        }
      },
      onUploadClick = { viewModel.uploadToGoogleSheet(activity) },
    )

    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val isWideLayout = maxWidth >= 840.dp

      if (isWideLayout) {
        if (uiState.activeTab == WorkspaceTab.DASHBOARD) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            DashboardSection(
              trades = uiState.trades,
              sheetName = uiState.sheetConfig.spreadsheetName,
              isGoogleAuthorized = uiState.isGoogleAuthorized,
              syncStatus = uiState.syncStatus,
              onPullFromSheet = {
                if (activity != null) viewModel.pullFromGoogleSheet(activity)
              },
              onConnectSheet = { viewModel.setShowConnectionDialog(true) },
              modifier = Modifier.widthIn(max = 980.dp).fillMaxHeight(),
            )
          }
        } else {
          Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
              TradeSwitcherStrip(
                currentTrade = uiState.currentTrade,
                selectedIndex = uiState.selectedIndex,
                totalTrades = uiState.trades.size,
                onPrevClick = { viewModel.goToPreviousTrade() },
                onNextClick = { viewModel.goToNextTrade(activity) },
                onNewTradeClick = { viewModel.createNewTrade(activity) },
              )
              val activeTrade = uiState.currentTrade
              if (activeTrade != null) {
                TradeFormSection(
                  trade = activeTrade,
                  syncStatus = uiState.syncStatus,
                  voiceState = voiceState,
                  onFieldChange = { field, value -> viewModel.updateCurrentField(field, value) },
                  onDictateField = { field ->
                    runWithAudioPermission { viewModel.toggleVoiceListening(field) }
                  },
                  onUploadClick = { viewModel.uploadToGoogleSheet(activity) },
                  onNextTradeClick = { viewModel.goToNextTrade(activity) },
                  modifier = Modifier.weight(1f),
                )
              }
            }
            VerticalDivider(thickness = 1.dp, color = gnomeColors.divider)
            TradeTableSection(
              trades = uiState.trades,
              selectedIndex = uiState.selectedIndex,
              sheetName = uiState.sheetConfig.spreadsheetName,
              onSelectTrade = { idx -> viewModel.selectTrade(idx) },
              modifier = Modifier.weight(1.1f).fillMaxHeight(),
            )
          }
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          if (uiState.activeTab != WorkspaceTab.DASHBOARD) {
            TradeSwitcherStrip(
              currentTrade = uiState.currentTrade,
              selectedIndex = uiState.selectedIndex,
              totalTrades = uiState.trades.size,
              onPrevClick = { viewModel.goToPreviousTrade() },
              onNextClick = { viewModel.goToNextTrade(activity) },
              onNewTradeClick = { viewModel.createNewTrade(activity) },
            )
          }

          when (uiState.activeTab) {
            WorkspaceTab.EDITOR -> {
              val activeTrade = uiState.currentTrade
              if (activeTrade != null) {
                TradeFormSection(
                  trade = activeTrade,
                  syncStatus = uiState.syncStatus,
                  voiceState = voiceState,
                  onFieldChange = { field, value -> viewModel.updateCurrentField(field, value) },
                  onDictateField = { field ->
                    runWithAudioPermission { viewModel.toggleVoiceListening(field) }
                  },
                  onUploadClick = { viewModel.uploadToGoogleSheet(activity) },
                  onNextTradeClick = { viewModel.goToNextTrade(activity) },
                  modifier = Modifier.weight(1f),
                )
              }
            }
            WorkspaceTab.DASHBOARD -> {
              DashboardSection(
                trades = uiState.trades,
                sheetName = uiState.sheetConfig.spreadsheetName,
                isGoogleAuthorized = uiState.isGoogleAuthorized,
                syncStatus = uiState.syncStatus,
                onPullFromSheet = {
                  if (activity != null) viewModel.pullFromGoogleSheet(activity)
                },
                onConnectSheet = { viewModel.setShowConnectionDialog(true) },
                modifier = Modifier.weight(1f),
              )
            }
            WorkspaceTab.TABLE -> {
              TradeTableSection(
                trades = uiState.trades,
                selectedIndex = uiState.selectedIndex,
                sheetName = uiState.sheetConfig.spreadsheetName,
                onSelectTrade = { idx ->
                  viewModel.selectTrade(idx)
                  viewModel.setActiveTab(WorkspaceTab.EDITOR)
                },
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    VoiceCommandDock(
      voiceState = voiceState,
      lastFeedback = uiState.lastVoiceFeedback,
      activeProfileName = voiceProfileStore.activeProfile.userName,
      trainedFieldCount = voiceProfileStore.activeProfile.trainedFieldCount,
      onToggleMic = { runWithAudioPermission { viewModel.toggleVoiceListening(null) } },
      onToggleContinuous = { enabled ->
        viewModel.setContinuousVoiceMode(enabled)
        if (enabled && !voiceState.isListening) {
          runWithAudioPermission { viewModel.toggleVoiceListening(null) }
        }
      },
      onSubmitTextCommand = { cmd -> viewModel.submitVoiceCommandText(cmd) },
      onOpenVoiceTraining = { viewModel.setShowVoiceTrainingDialog(true) },
      onShowCommandsHelp = { viewModel.setShowVoiceHelpDialog(true) },
    )
  }

  if (uiState.showConnectionDialog) {
    SheetConnectionDialog(
      config = uiState.sheetConfig,
      isAuthorized = uiState.isGoogleAuthorized,
      connectedEmail = uiState.connectedEmail,
      customOAuthClientId = uiState.customOAuthClientId,
      authMethod = uiState.authMethod,
      syncStatus = uiState.syncStatus,
      onConnectClick = { customInput, customClientId ->
        if (activity != null) {
          viewModel.connectAndPullFromGoogleSheets(activity, customInput, customClientId)
        }
      },
      onBrowserOAuthClick = { customClientId, customInput ->
        if (activity != null) {
          viewModel.connectWithBrowserOAuth(activity, customClientId, customInput)
        }
      },
      onPullClick = {
        if (activity != null) {
          viewModel.pullFromGoogleSheet(activity)
        }
      },
      onSwitchAccountClick = {
        if (activity != null) {
          viewModel.switchGoogleAccount(activity)
        }
      },
      onDismiss = { viewModel.setShowConnectionDialog(false) },
    )
  }

  if (uiState.showVoiceHelpDialog) {
    VoiceCommandsDialog(onDismiss = { viewModel.setShowVoiceHelpDialog(false) })
  }

  if (showVoiceTrainingDialog) {
    VoiceTrainingDialog(
      storeState = voiceProfileStore,
      voiceState = voiceState,
      lastFeedback = uiState.lastVoiceFeedback,
      onSelectProfile = { profileId -> viewModel.selectVoiceProfile(profileId) },
      onCreateProfile = { name -> viewModel.createVoiceProfile(name) },
      onTrainField = { field: TradeField ->
        runWithAudioPermission { viewModel.startVoiceTrainingForField(field) }
      },
      onTrainAction = { action: VoiceAction ->
        runWithAudioPermission { viewModel.startVoiceTrainingForAction(action) }
      },
      onAddManualFieldAlias = { field, phrase -> viewModel.addManualFieldAlias(field, phrase) },
      onRemoveFieldAlias = { alias -> viewModel.removeFieldAlias(alias) },
      onRemoveActionAlias = { alias -> viewModel.removeActionAlias(alias) },
      onResetProfile = { viewModel.resetActiveVoiceProfile() },
      onDismiss = { viewModel.setShowVoiceTrainingDialog(false) },
    )
  }
}
