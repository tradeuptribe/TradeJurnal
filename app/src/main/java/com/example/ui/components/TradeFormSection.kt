package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.outlined.Description
import com.example.R
import com.example.data.local.StorageMode
import com.example.model.SyncStatus
import com.example.model.TradeEntry
import com.example.model.TradeField
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors
import com.example.voice.VoiceUiState
import java.util.Locale

@Composable
fun TradeFormSection(
  trade: TradeEntry,
  syncStatus: SyncStatus,
  voiceState: VoiceUiState,
  storageMode: StorageMode = StorageMode.GOOGLE_SHEETS,
  databaseName: String = TradeEntry.DEFAULT_SHEET_NAME,
  onFieldChange: (TradeField, String) -> Unit,
  onDictateField: (TradeField) -> Unit,
  onUploadClick: () -> Unit,
  onNextTradeClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gnomeColors = LocalGnomeColors.current
  val scrollState = rememberScrollState()

  key(trade.localId) {
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(scrollState)
        .padding(horizontal = 12.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Compact Card 1: Trade Identity, Instrument, EntryPrice, StopLoss & Price Levels
    // Kept compact so EntryPrice, StopLoss, and Context are all visible together!
    GnomeBoxedCard {
      Column(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Row 1: Trade No | Date | Day | Direction
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          GnomeCompactInput(
            label = "No",
            value = trade.tradeNo,
            onValueChange = { onFieldChange(TradeField.TRADE_NO, it) },
            monospace = true,
            keyboardType = KeyboardType.Number,
            modifier = Modifier.weight(0.55f).testTag("input_trade_no"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_date),
            value = trade.date,
            onValueChange = { onFieldChange(TradeField.DATE, it) },
            monospace = true,
            trailingIcon = {
              Icon(
                imageVector = Icons.Outlined.Today,
                contentDescription = "Set today's date",
                modifier =
                  Modifier.size(16.dp)
                    .clickable { onFieldChange(TradeField.DATE, TradeEntry.todayDateString()) },
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            modifier = Modifier.weight(1.25f).testTag("input_date"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_day),
            value = trade.day,
            onValueChange = { onFieldChange(TradeField.DAY, it) },
            modifier = Modifier.weight(0.95f).testTag("input_day"),
          )

          // Compact Long/Short segmented pill
          val isLong = !trade.direction.equals(TradeEntry.DIRECTION_SHORT, ignoreCase = true)
          Column(
            modifier = Modifier.weight(1.1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = stringResource(R.string.label_direction),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .height(38.dp)
                  .clip(RoundedCornerShape(7.dp))
                  .border(1.dp, gnomeColors.cardBorder, RoundedCornerShape(7.dp)),
            ) {
              Box(
                modifier =
                  Modifier.weight(1f)
                    .height(38.dp)
                    .background(
                      if (isLong) gnomeColors.longContainer
                      else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable {
                      onFieldChange(TradeField.DIRECTION, TradeEntry.DIRECTION_LONG)
                    }
                    .testTag("direction_long_button"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = "Long",
                  style = MaterialTheme.typography.labelMedium,
                  color =
                    if (isLong) gnomeColors.longGreen
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Box(
                modifier =
                  Modifier.weight(1f)
                    .height(38.dp)
                    .background(
                      if (!isLong) gnomeColors.shortContainer
                      else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable {
                      onFieldChange(TradeField.DIRECTION, TradeEntry.DIRECTION_SHORT)
                    }
                    .testTag("direction_short_button"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = "Short",
                  style = MaterialTheme.typography.labelMedium,
                  color =
                    if (!isLong) gnomeColors.shortRed
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // Row 2: Instrument + quick presets
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          GnomeCompactInput(
            label = stringResource(R.string.label_instrument),
            value = trade.instrument,
            onValueChange = { onFieldChange(TradeField.INSTRUMENT, it) },
            modifier = Modifier.weight(1.3f).testTag("input_instrument"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_entry_time),
            value = trade.entryTime,
            onValueChange = { onFieldChange(TradeField.ENTRY_TIME, it) },
            monospace = true,
            trailingIcon = {
              Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = "Set current entry time",
                modifier =
                  Modifier.size(15.dp)
                    .clickable { onFieldChange(TradeField.ENTRY_TIME, TradeEntry.nowTimeString()) },
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            modifier = Modifier.weight(0.85f).testTag("input_entry_time"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_exit_time),
            value = trade.exitTime,
            onValueChange = { onFieldChange(TradeField.EXIT_TIME, it) },
            monospace = true,
            trailingIcon = {
              Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = "Set current exit time",
                modifier =
                  Modifier.size(15.dp)
                    .clickable { onFieldChange(TradeField.EXIT_TIME, TradeEntry.nowTimeString()) },
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            modifier = Modifier.weight(0.85f).testTag("input_exit_time"),
          )
        }

        // Quick Instrument chips strip
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf("NIFTY 50", "BANKNIFTY", "FINNIFTY", "SENSEX", "MIDCPNIFTY").forEach { symbol ->
            val selected = trade.instrument.equals(symbol, ignoreCase = true)
            Surface(
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .clickable { onFieldChange(TradeField.INSTRUMENT, symbol) },
              shape = RoundedCornerShape(6.dp),
              color =
                if (selected) gnomeColors.infoBlueTint
                else MaterialTheme.colorScheme.surfaceVariant,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) MaterialTheme.colorScheme.primary else gnomeColors.cardBorder,
                ),
            ) {
              Text(
                text = symbol,
                style = MaterialTheme.typography.labelSmall,
                color =
                  if (selected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }

        // Row 3: EntryPrice | StopLoss | Target (Prominent & compact!)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          GnomeCompactInput(
            label = stringResource(R.string.label_entry_price),
            value = trade.entryPrice,
            onValueChange = { onFieldChange(TradeField.ENTRY_PRICE, it) },
            monospace = true,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f).testTag("input_entry_price"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_stop_loss),
            value = trade.stopLoss,
            onValueChange = { onFieldChange(TradeField.STOP_LOSS, it) },
            monospace = true,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f).testTag("input_stop_loss"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_target),
            value = trade.target,
            onValueChange = { onFieldChange(TradeField.TARGET, it) },
            monospace = true,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f).testTag("input_target"),
          )
        }

        // Row 4: ExitPrice | Position Size | Points / R:R summary
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          GnomeCompactInput(
            label = stringResource(R.string.label_exit_price),
            value = trade.exitPrice,
            onValueChange = { onFieldChange(TradeField.EXIT_PRICE, it) },
            monospace = true,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f).testTag("input_exit_price"),
          )
          GnomeCompactInput(
            label = stringResource(R.string.label_position_size),
            value = trade.positionSize,
            onValueChange = { onFieldChange(TradeField.POSITION_SIZE, it) },
            monospace = true,
            modifier = Modifier.weight(1f).testTag("input_position_size"),
          )

          val pts = trade.computePointsDelta()
          val rr = trade.computeRiskReward()
          Surface(
            shape = RoundedCornerShape(7.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, gnomeColors.cardBorder),
            modifier = Modifier.weight(1f).height(38.dp),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
              verticalArrangement = Arrangement.Center,
            ) {
              if (pts != null) {
                val positive = pts >= 0
                Text(
                  text = String.format(Locale.US, "%s%.1f pts", if (positive) "+" else "", pts),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (positive) gnomeColors.longGreen else gnomeColors.shortRed,
                )
              } else {
                Text(
                  text = rr?.let { "R:R $it" } ?: "R:R —",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }

    // Card 2: Context (Visible directly below EntryPrice & StopLoss, auto-expands for >200 chars!)
    val isDictatingContext =
      voiceState.isListening && voiceState.focusedField == TradeField.CONTEXT
    GnomeBoxedCard {
      Column(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.label_context),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
              shape = RoundedCornerShape(6.dp),
              color =
                if (trade.context.length >= 200) gnomeColors.longContainer
                else MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Text(
                text = "${trade.context.length} chars",
                style = MaterialTheme.typography.labelSmall,
                color =
                  if (trade.context.length >= 200) gnomeColors.longGreen
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }

          Surface(
            modifier =
              Modifier.clip(RoundedCornerShape(7.dp))
                .clickable { onDictateField(TradeField.CONTEXT) }
                .testTag("dictate_context_button"),
            shape = RoundedCornerShape(7.dp),
            color =
              if (isDictatingContext) gnomeColors.shortContainer
              else MaterialTheme.colorScheme.surfaceVariant,
            border =
              BorderStroke(
                1.dp,
                if (isDictatingContext) gnomeColors.shortRed else gnomeColors.cardBorder,
              ),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (isDictatingContext) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = "Dictate context",
                modifier = Modifier.size(14.dp),
                tint =
                  if (isDictatingContext) gnomeColors.shortRed
                  else MaterialTheme.colorScheme.primary,
              )
              Text(
                text =
                  if (isDictatingContext) stringResource(R.string.action_stop_dictation)
                  else stringResource(R.string.action_dictate),
                style = MaterialTheme.typography.labelMedium,
                color =
                  if (isDictatingContext) gnomeColors.shortRed
                  else MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }

        OutlinedTextField(
          value = trade.context,
          onValueChange = { onFieldChange(TradeField.CONTEXT, it) },
          placeholder = {
            Text(
              text =
                "Say \"Enter context ...\" or type notes (auto-expands cleanly for 200+ characters)...",
              style = MaterialTheme.typography.bodySmall,
            )
          },
          singleLine = false,
          minLines = 3,
          maxLines = Int.MAX_VALUE,
          textStyle = MaterialTheme.typography.bodyMedium,
          shape = RoundedCornerShape(8.dp),
          colors = gnomeTextFieldColors(),
          modifier = Modifier.fillMaxWidth().wrapContentHeight().testTag("input_context"),
        )
      }
    }

    // Card 3: Trade Review (Auto-Expanding)
    val isDictatingReview =
      voiceState.isListening && voiceState.focusedField == TradeField.TRADE_REVIEW
    GnomeBoxedCard {
      Column(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.label_trade_review),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Surface(
            modifier =
              Modifier.clip(RoundedCornerShape(7.dp))
                .clickable { onDictateField(TradeField.TRADE_REVIEW) }
                .testTag("dictate_review_button"),
            shape = RoundedCornerShape(7.dp),
            color =
              if (isDictatingReview) gnomeColors.shortContainer
              else MaterialTheme.colorScheme.surfaceVariant,
            border =
              BorderStroke(
                1.dp,
                if (isDictatingReview) gnomeColors.shortRed else gnomeColors.cardBorder,
              ),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (isDictatingReview) Icons.Outlined.Stop else Icons.Outlined.Mic,
                contentDescription = "Dictate trade review",
                modifier = Modifier.size(14.dp),
                tint =
                  if (isDictatingReview) gnomeColors.shortRed
                  else MaterialTheme.colorScheme.primary,
              )
              Text(
                text =
                  if (isDictatingReview) stringResource(R.string.action_stop_dictation)
                  else stringResource(R.string.action_dictate),
                style = MaterialTheme.typography.labelMedium,
                color =
                  if (isDictatingReview) gnomeColors.shortRed
                  else MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }

        OutlinedTextField(
          value = trade.tradeReview,
          onValueChange = { onFieldChange(TradeField.TRADE_REVIEW, it) },
          placeholder = {
            Text(
              text = "Say \"Enter trade review ...\" or type execution reflection...",
              style = MaterialTheme.typography.bodySmall,
            )
          },
          singleLine = false,
          minLines = 2,
          maxLines = Int.MAX_VALUE,
          textStyle = MaterialTheme.typography.bodyMedium,
          shape = RoundedCornerShape(8.dp),
          colors = gnomeTextFieldColors(),
          modifier = Modifier.fillMaxWidth().wrapContentHeight().testTag("input_trade_review"),
        )
      }
    }

    // Card 4: Upload to Google Sheet & Sync Status
    GnomeBoxedCard {
      Column(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val isSyncing = syncStatus is SyncStatus.Syncing
          val isCsv = storageMode == StorageMode.OFFLINE_CSV
          Button(
            onClick = onUploadClick,
            enabled = !isSyncing,
            shape = RoundedCornerShape(8.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            modifier =
              Modifier.weight(1.3f)
                .minimumInteractiveComponentSize()
                .testTag("form_upload_button"),
          ) {
            if (isSyncing) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(
                imageVector =
                  if (isCsv) Icons.Outlined.Description else Icons.Outlined.CloudUpload,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (isCsv) "Save to CSV"
                else stringResource(R.string.action_upload_to_sheet),
              style = MaterialTheme.typography.labelLarge,
            )
          }

          OutlinedButton(
            onClick = onNextTradeClick,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, gnomeColors.cardBorder),
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("form_next_trade_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Add,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Next Trade",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }

        HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)

        Row(
          modifier = Modifier.fillMaxWidth().testTag("form_sync_status_indicator"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val isCsv = storageMode == StorageMode.OFFLINE_CSV
          when (syncStatus) {
            is SyncStatus.Success -> {
              Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Sync success",
                tint = gnomeColors.longGreen,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Success: ${syncStatus.message} (${syncStatus.timestamp})",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = gnomeColors.longGreen,
              )
            }
            is SyncStatus.Syncing -> {
              CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
              Text(
                text = syncStatus.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            is SyncStatus.PendingChanges -> {
              Icon(
                imageVector =
                  if (isCsv) Icons.Outlined.Description else Icons.Outlined.CloudUpload,
                contentDescription = "Pending upload",
                tint = gnomeColors.pendingAmber,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text =
                  when {
                    isCsv -> "Pending save to $databaseName • Tap Save to CSV"
                    trade.sheetRowIndex != null ->
                      "Sheet Row #${trade.sheetRowIndex} modified • Tap Upload or say \"Upload\""
                    else -> "Ready to append as new row • Tap Upload or say \"Upload\""
                  },
                style = MaterialTheme.typography.bodySmall,
                color = gnomeColors.pendingAmber,
              )
            }
            is SyncStatus.Error -> {
              Text(
                text = syncStatus.message,
                style = MaterialTheme.typography.bodySmall,
                color = gnomeColors.shortRed,
              )
            }
            SyncStatus.Idle -> {
              Icon(
                imageVector =
                  if (isCsv) Icons.Outlined.Description else Icons.Outlined.CloudDone,
                contentDescription = "Synced",
                tint = gnomeColors.longGreen,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text =
                  when {
                    isCsv && trade.sheetRowIndex != null ->
                      "Row #${trade.sheetRowIndex} saved in $databaseName"
                    isCsv -> "Live CSV database active ($databaseName)"
                    trade.sheetRowIndex != null ->
                      "Row #${trade.sheetRowIndex} up to date in $databaseName"
                    else -> "Connected to $databaseName"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = gnomeColors.longGreen,
              )
            }
            SyncStatus.Disconnected -> {
              Text(
                text =
                  "Saved locally • Create an Offline CSV file or connect Google Sheets",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))
  }
  }
}

@Composable
private fun GnomeCompactInput(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  monospace: Boolean = false,
  keyboardType: KeyboardType = KeyboardType.Text,
  trailingIcon: (@Composable () -> Unit)? = null,
) {
  val gnomeColors = LocalGnomeColors.current
  val textStyle: TextStyle =
    if (monospace) {
      MaterialTheme.typography.bodySmall.copy(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface,
      )
    } else {
      MaterialTheme.typography.bodySmall.copy(
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
    Surface(
      shape = RoundedCornerShape(7.dp),
      color = MaterialTheme.colorScheme.background,
      border = BorderStroke(1.dp, gnomeColors.cardBorder),
      modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicTextField(
          value = value,
          onValueChange = onValueChange,
          singleLine = true,
          textStyle = textStyle,
          keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier = Modifier.weight(1f),
          decorationBox = { innerTextField ->
            if (value.isEmpty()) {
              Text(
                text = "—",
                style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
                textAlign = TextAlign.Start,
              )
            }
            innerTextField()
          },
        )
        if (trailingIcon != null) {
          Spacer(modifier = Modifier.width(4.dp))
          trailingIcon()
        }
      }
    }
  }
}

@Composable
private fun gnomeTextFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = LocalGnomeColors.current.cardBorder,
    focusedContainerColor = MaterialTheme.colorScheme.background,
    unfocusedContainerColor = MaterialTheme.colorScheme.background,
  )
