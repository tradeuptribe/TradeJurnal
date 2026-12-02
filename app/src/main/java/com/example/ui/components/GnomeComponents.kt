package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.StorageMode
import com.example.model.SyncStatus
import com.example.model.TradeEntry
import com.example.ui.WorkspaceTab
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors
import com.example.voice.VoiceUiState

@Composable
fun GnomeBoxedCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, gnomeColors.cardBorder),
    tonalElevation = 0.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth(), content = content)
  }
}

@Composable
fun GnomeHeaderBar(
  sheetName: String,
  storageMode: StorageMode = StorageMode.GOOGLE_SHEETS,
  isConnected: Boolean,
  syncStatus: SyncStatus,
  activeTab: WorkspaceTab,
  showTabSwitcher: Boolean,
  onOpenConnectionDialog: () -> Unit,
  onUploadClick: () -> Unit,
  onSelectTab: (WorkspaceTab) -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  val isSyncing = syncStatus is SyncStatus.Syncing
  val isSynced = syncStatus is SyncStatus.Success
  val isCsv = storageMode == StorageMode.OFFLINE_CSV

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(gnomeColors.headerBarBg)
        .statusBarsPadding()
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      // Left: Database connection pill (Offline CSV or Google Sheet)
      Surface(
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onOpenConnectionDialog)
            .testTag("sheet_connection_button"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, gnomeColors.cardBorder),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier =
              Modifier.size(8.dp)
                .clip(CircleShape)
                .background(
                  when {
                    syncStatus is SyncStatus.Error -> gnomeColors.shortRed
                    isConnected && syncStatus is SyncStatus.PendingChanges ->
                      gnomeColors.pendingAmber
                    isConnected -> gnomeColors.longGreen
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                  }
                )
          )
          Icon(
            imageVector =
              if (isCsv) Icons.Outlined.Description else Icons.Outlined.TableChart,
            contentDescription = if (isCsv) "Offline CSV database" else "Google Sheet status",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      // Center: GNOME-style centered title + database subtitle
      Column(
        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (isCsv) "CSV • $sheetName" else sheetName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Right: Quick Save CSV / Upload button with status indicator
      Button(
        onClick = onUploadClick,
        enabled = !isSyncing,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor =
              if (isSynced) gnomeColors.longGreen else MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("header_upload_button"),
      ) {
        if (isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(15.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
        } else {
          Icon(
            imageVector =
              when {
                isSynced -> Icons.Outlined.CloudDone
                isCsv -> Icons.Outlined.Description
                else -> Icons.Outlined.CloudUpload
              },
            contentDescription = stringResource(R.string.action_upload),
            modifier = Modifier.size(16.dp),
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text =
            when {
              isSynced -> "Saved"
              isCsv -> "Save CSV"
              else -> stringResource(R.string.action_upload)
            },
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }

    if (showTabSwitcher) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.Center,
      ) {
        GnomeSegmentedSwitcher(
          activeTab = activeTab,
          onSelectTab = onSelectTab,
        )
      }
    }

    HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
  }
}

@Composable
private fun GnomeSegmentedSwitcher(
  activeTab: WorkspaceTab,
  onSelectTab: (WorkspaceTab) -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = MaterialTheme.colorScheme.background,
    border = BorderStroke(1.dp, gnomeColors.cardBorder),
  ) {
    Row(modifier = Modifier.padding(2.dp)) {
      WorkspaceTab.entries.forEach { tab ->
        val selected = tab == activeTab
        val label =
          when (tab) {
            WorkspaceTab.EDITOR -> stringResource(R.string.view_editor)
            WorkspaceTab.DASHBOARD -> stringResource(R.string.view_dashboard)
            WorkspaceTab.TABLE -> stringResource(R.string.view_table)
          }
        Surface(
          modifier =
            Modifier.clip(RoundedCornerShape(7.dp))
              .clickable { onSelectTab(tab) }
              .testTag("tab_${tab.name.lowercase()}"),
          shape = RoundedCornerShape(7.dp),
          color =
            if (selected) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.background,
          border = if (selected) BorderStroke(1.dp, gnomeColors.cardBorder) else null,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            if (tab == WorkspaceTab.TABLE || tab == WorkspaceTab.DASHBOARD) {
              Icon(
                imageVector =
                  if (tab == WorkspaceTab.DASHBOARD) Icons.Outlined.BarChart
                  else Icons.Outlined.GridOn,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint =
                  if (selected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = label,
              style = MaterialTheme.typography.labelLarge,
              color =
                if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
fun SyncStatusBanner(
  syncStatus: SyncStatus,
  dirtyCount: Int,
  storageMode: StorageMode = StorageMode.GOOGLE_SHEETS,
  databaseName: String = TradeEntry.DEFAULT_SHEET_NAME,
  onConnectClick: () -> Unit,
  onUseOfflineCsvClick: () -> Unit = {},
  onUploadClick: () -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  val isCsv = storageMode == StorageMode.OFFLINE_CSV

  val (bgColor, contentColor, icon, text, actionLabel, onAction) =
    when (syncStatus) {
      is SyncStatus.Success ->
        BannerData(
          bg = gnomeColors.longContainer,
          fg = gnomeColors.longGreen,
          icon = Icons.Outlined.CheckCircle,
          text = "${syncStatus.message} • ${syncStatus.timestamp}",
          actionLabel = null,
          onAction = null,
        )
      is SyncStatus.Syncing ->
        BannerData(
          bg = gnomeColors.infoBlueTint,
          fg = MaterialTheme.colorScheme.primary,
          icon = Icons.Outlined.Sync,
          text = syncStatus.message,
          actionLabel = null,
          onAction = null,
        )
      is SyncStatus.PendingChanges ->
        BannerData(
          bg = gnomeColors.pendingContainer,
          fg = gnomeColors.pendingAmber,
          icon = if (isCsv) Icons.Outlined.Description else Icons.Outlined.CloudUpload,
          text =
            if (isCsv) "Changes pending save to $databaseName"
            else if (dirtyCount > 0) "$dirtyCount unsaved trade change(s) ready to upload"
            else "Local changes pending upload",
          actionLabel = if (isCsv) "Save CSV" else "Upload",
          onAction = onUploadClick,
        )
      is SyncStatus.Error ->
        BannerData(
          bg = gnomeColors.shortContainer,
          fg = gnomeColors.shortRed,
          icon = Icons.Outlined.ErrorOutline,
          text = syncStatus.message,
          actionLabel = if (isCsv) "Retry" else "Offline CSV",
          onAction = if (isCsv) onUploadClick else onUseOfflineCsvClick,
        )
      SyncStatus.Disconnected ->
        BannerData(
          bg = MaterialTheme.colorScheme.surfaceVariant,
          fg = MaterialTheme.colorScheme.onSurfaceVariant,
          icon = Icons.Outlined.CloudOff,
          text = "Offline draft • Create a CSV file or connect Google Sheets",
          actionLabel = "Create CSV",
          onAction = onUseOfflineCsvClick,
        )
      SyncStatus.Idle ->
        BannerData(
          bg = gnomeColors.longContainer,
          fg = gnomeColors.longGreen,
          icon = if (isCsv) Icons.Outlined.Description else Icons.Outlined.CloudDone,
          text =
            if (isCsv) "Offline CSV database active • $databaseName"
            else "Connected to $databaseName",
          actionLabel = null,
          onAction = null,
        )
    }

  Column(modifier = Modifier.fillMaxWidth().testTag("sync_status_banner")) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .background(bgColor)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (syncStatus is SyncStatus.Syncing) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          strokeWidth = 2.dp,
          color = contentColor,
        )
      } else {
        Icon(
          imageVector = icon,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
          tint = contentColor,
        )
      }
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = contentColor,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (actionLabel != null && onAction != null) {
        TextButton(
          onClick = onAction,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("banner_primary_action"),
        ) {
          Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
          )
        }
      }
      if (syncStatus is SyncStatus.Disconnected) {
        TextButton(
          onClick = onConnectClick,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("banner_sheets_action"),
        ) {
          Text(
            text = "Sheets",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
    HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
  }
}

private data class BannerData(
  val bg: androidx.compose.ui.graphics.Color,
  val fg: androidx.compose.ui.graphics.Color,
  val icon: androidx.compose.ui.graphics.vector.ImageVector,
  val text: String,
  val actionLabel: String?,
  val onAction: (() -> Unit)?,
)

@Composable
fun TradeSwitcherStrip(
  currentTrade: TradeEntry?,
  selectedIndex: Int,
  totalTrades: Int,
  onPrevClick: () -> Unit,
  onNextClick: () -> Unit,
  onNewTradeClick: () -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  GnomeBoxedCard(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onPrevClick,
          enabled = selectedIndex > 0,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("prev_trade_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = stringResource(R.string.action_prev_trade),
          )
        }

        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
          val tradeLabel =
            if (currentTrade != null) {
              "Trade #${currentTrade.tradeNo.ifBlank { (selectedIndex + 1).toString() }}"
            } else {
              "No Trades"
            }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = tradeLabel,
              style =
                MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (currentTrade != null) {
              val isShort =
                currentTrade.direction.equals(TradeEntry.DIRECTION_SHORT, ignoreCase = true)
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (isShort) gnomeColors.shortContainer else gnomeColors.longContainer,
              ) {
                Text(
                  text = currentTrade.direction.ifBlank { TradeEntry.DIRECTION_LONG },
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isShort) gnomeColors.shortRed else gnomeColors.longGreen,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text =
              "${selectedIndex + 1} of ${totalTrades.coerceAtLeast(1)} • ${currentTrade?.instrument ?: TradeEntry.DEFAULT_INSTRUMENT}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        IconButton(
          onClick = onNextClick,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("next_trade_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = stringResource(R.string.action_next_trade),
          )
        }
      }

      OutlinedButton(
        onClick = onNewTradeClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("new_trade_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.action_new_trade),
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

@Composable
fun VoiceCommandDock(
  voiceState: VoiceUiState,
  lastFeedback: String?,
  activeProfileName: String,
  trainedFieldCount: Int,
  onToggleMic: () -> Unit,
  onToggleContinuous: (Boolean) -> Unit,
  onSubmitTextCommand: (String) -> Unit,
  onOpenVoiceTraining: () -> Unit,
  onShowCommandsHelp: () -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  var showCommandBar by rememberSaveable { mutableStateOf(false) }
  var commandInput by rememberSaveable { mutableStateOf("") }

  val pulseScale by
    animateFloatAsState(
      targetValue =
        if (voiceState.isListening) 1f + (voiceState.audioLevelNormalized * 0.14f) else 1f,
      animationSpec = spring(stiffness = 500f),
      label = "micPulse",
    )

  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = gnomeColors.headerBarBg,
    tonalElevation = 0.dp,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    ) {
      HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)

      // Live transcript / parsed keyword chips
      AnimatedVisibility(
        visible =
          voiceState.isListening ||
            voiceState.matchedKeywords.isNotEmpty() ||
            !lastFeedback.isNullOrBlank() ||
            !voiceState.errorMessage.isNullOrBlank(),
      ) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val statusLine =
            when {
              !voiceState.errorMessage.isNullOrBlank() -> voiceState.errorMessage
              voiceState.partialTranscript.isNotBlank() -> "\"${voiceState.partialTranscript}\""
              voiceState.isListening && voiceState.focusedField != null ->
                "Dictating ${voiceState.focusedField.columnHeader}... speak freely"
              voiceState.isListening ->
                "Listening ($activeProfileName) — say \"Enter entry price 25600\", \"New trade\", or \"Upload\"..."
              !lastFeedback.isNullOrBlank() -> lastFeedback
              else -> voiceState.lastFinalTranscript
            }

          if (statusLine.isNotBlank()) {
            Text(
              text = statusLine,
              style = MaterialTheme.typography.bodySmall,
              color =
                if (!voiceState.errorMessage.isNullOrBlank()) gnomeColors.shortRed
                else MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }

          if (voiceState.matchedKeywords.isNotEmpty()) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              voiceState.matchedKeywords.forEach { tag ->
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = gnomeColors.infoBlueTint,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                ) {
                  Text(
                    text = tag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }
      }

      AnimatedVisibility(visible = showCommandBar) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = commandInput,
            onValueChange = { commandInput = it },
            placeholder = {
              Text(
                text = "Type command: e.g. Enter entry price 25600",
                style = MaterialTheme.typography.bodySmall,
              )
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            shape = RoundedCornerShape(8.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions =
              KeyboardActions(
                onSend = {
                  if (commandInput.isNotBlank()) {
                    onSubmitTextCommand(commandInput)
                    commandInput = ""
                  }
                },
              ),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = gnomeColors.cardBorder,
                focusedContainerColor = MaterialTheme.colorScheme.background,
                unfocusedContainerColor = MaterialTheme.colorScheme.background,
              ),
            modifier = Modifier.weight(1f).testTag("voice_command_text_input"),
          )
          IconButton(
            onClick = {
              if (commandInput.isNotBlank()) {
                onSubmitTextCommand(commandInput)
                commandInput = ""
              }
            },
            enabled = commandInput.isNotBlank(),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_command_send_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Send,
              contentDescription = "Run command",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        // Left: Mic toggle button
        Button(
          onClick = onToggleMic,
          shape = RoundedCornerShape(10.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor =
                if (voiceState.isListening) gnomeColors.shortRed
                else MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier =
            Modifier.scale(pulseScale)
              .minimumInteractiveComponentSize()
              .testTag("mic_toggle_button"),
        ) {
          Icon(
            imageVector = if (voiceState.isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
            contentDescription = if (voiceState.isListening) "Stop listening" else "Start voice command",
            modifier = Modifier.size(17.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = if (voiceState.isListening) "Listening" else "Voice Mic",
            style = MaterialTheme.typography.labelLarge,
          )
        }

        // Center: Continuous Hands-free switch
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Live",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Switch(
            checked = voiceState.continuousMode,
            onCheckedChange = onToggleContinuous,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
              ),
            modifier = Modifier.testTag("hands_free_switch"),
          )
        }

        // Right: Train Voice button + Cmd toggle + Commands Help
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          OutlinedButton(
            onClick = onOpenVoiceTraining,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, gnomeColors.cardBorder),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("train_voice_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.RecordVoiceOver,
              contentDescription = "Train voice for user",
              modifier = Modifier.size(15.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (trainedFieldCount > 0) "Train ($trainedFieldCount)" else "Train",
              style = MaterialTheme.typography.labelMedium,
            )
          }

          IconButton(
            onClick = { showCommandBar = !showCommandBar },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_command_bar_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Keyboard,
              contentDescription = "Toggle text command bar",
              tint =
                if (showCommandBar) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          IconButton(
            onClick = onShowCommandsHelp,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_help_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
              contentDescription = stringResource(R.string.action_voice_help),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
