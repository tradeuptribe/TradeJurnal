package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.TradeField
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors
import com.example.voice.VoiceAction
import com.example.voice.VoiceProfileStoreState
import com.example.voice.VoiceTarget
import com.example.voice.VoiceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceTrainingDialog(
  storeState: VoiceProfileStoreState,
  voiceState: VoiceUiState,
  lastFeedback: String?,
  onSelectProfile: (String) -> Unit,
  onCreateProfile: (String) -> Unit,
  onTrainField: (TradeField) -> Unit,
  onTrainAction: (VoiceAction) -> Unit,
  onAddManualFieldAlias: (TradeField, String) -> Unit,
  onRemoveFieldAlias: (String) -> Unit,
  onRemoveActionAlias: (String) -> Unit,
  onResetProfile: () -> Unit,
  onDismiss: () -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  val activeProfile = storeState.activeProfile
  var newProfileName by remember { mutableStateOf("") }
  var customAliasText by remember { mutableStateOf("") }
  var customAliasTargetField by remember { mutableStateOf(TradeField.ENTRY_PRICE) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(14.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.RecordVoiceOver,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          Text(
            text = "Voice Profile Training",
            style = MaterialTheme.typography.titleLarge,
          )
          Text(
            text =
              "${activeProfile.userName} • ${activeProfile.trainedFieldCount}/14 fields trained",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    text = {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .testTag("voice_training_dialog"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text =
            "Train TradeupTribe-Tradebook to your voice. Tap Speak and say \"Enter <field name>\" (e.g. \"Enter entry price\") — the app learns your pronunciation and speech-to-text patterns.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Profile Switcher / Individual User Selector
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Individual User Profiles",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              storeState.profiles.forEach { profile ->
                val selected = profile.profileId == activeProfile.profileId
                Surface(
                  onClick = { onSelectProfile(profile.profileId) },
                  shape = RoundedCornerShape(8.dp),
                  color =
                    if (selected) gnomeColors.infoBlueTint
                    else MaterialTheme.colorScheme.surface,
                  border =
                    BorderStroke(
                      1.dp,
                      if (selected) MaterialTheme.colorScheme.primary else gnomeColors.cardBorder,
                    ),
                ) {
                  Text(
                    text = profile.userName,
                    style = MaterialTheme.typography.labelMedium,
                    color =
                      if (selected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OutlinedTextField(
                value = newProfileName,
                onValueChange = { newProfileName = it },
                placeholder = { Text("New user name...", style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f),
              )
              OutlinedButton(
                onClick = {
                  if (newProfileName.isNotBlank()) {
                    onCreateProfile(newProfileName)
                    newProfileName = ""
                  }
                },
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Outlined.PersonAdd,
                  contentDescription = "Add user profile",
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }

        // Live Training Status
        if (voiceState.isListening || !lastFeedback.isNullOrBlank() || !voiceState.errorMessage.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color =
              if (!voiceState.errorMessage.isNullOrBlank()) gnomeColors.shortContainer
              else gnomeColors.infoBlueTint,
            border =
              BorderStroke(
                1.dp,
                if (!voiceState.errorMessage.isNullOrBlank()) gnomeColors.shortRed
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
              ),
          ) {
            Text(
              text =
                when {
                  !voiceState.errorMessage.isNullOrBlank() -> voiceState.errorMessage
                  voiceState.partialTranscript.isNotBlank() ->
                    "Hearing: \"${voiceState.partialTranscript}\""
                  voiceState.isListening -> "Listening to your voice sample..."
                  else -> lastFeedback.orEmpty()
                },
              style = MaterialTheme.typography.bodySmall,
              color =
                if (!voiceState.errorMessage.isNullOrBlank()) gnomeColors.shortRed
                else MaterialTheme.colorScheme.primary,
              modifier = Modifier.fillMaxWidth().padding(10.dp),
            )
          }
        }

        // Action Commands Training
        Text(
          text = "Navigation & Sync Commands",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            val actions =
              listOf(
                VoiceAction.NEW_TRADE to ("New trade" to "Starts a new trade row"),
                VoiceAction.NEXT_TRADE to ("Next trade" to "Moves to next trade"),
                VoiceAction.UPLOAD to ("Upload" to "Uploads data to Google Sheet"),
              )
            actions.forEachIndexed { idx, (action, meta) ->
              val isTrainingThis =
                voiceState.isListening &&
                  (voiceState.activeTarget as? VoiceTarget.TrainAction)?.action == action
              val aliases = activeProfile.aliasesForAction(action)
              TrainingItemRow(
                title = meta.first,
                promptHint = "Say: \"${meta.first}\"",
                aliases = aliases,
                isRecording = isTrainingThis,
                onSpeakClick = { onTrainAction(action) },
                onRemoveAlias = onRemoveActionAlias,
              )
              if (idx < actions.lastIndex) {
                HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
              }
            }
          }
        }

        // Trade Fields Training ("Enter <field name>")
        Text(
          text = "Form Fields (Say \"Enter <field name>\")",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            val orderedFields =
              listOf(
                TradeField.ENTRY_PRICE,
                TradeField.STOP_LOSS,
                TradeField.TARGET,
                TradeField.EXIT_PRICE,
                TradeField.POSITION_SIZE,
                TradeField.INSTRUMENT,
                TradeField.DIRECTION,
                TradeField.CONTEXT,
                TradeField.TRADE_REVIEW,
                TradeField.ENTRY_TIME,
                TradeField.EXIT_TIME,
                TradeField.TRADE_NO,
                TradeField.DATE,
                TradeField.DAY,
              )
            orderedFields.forEachIndexed { idx, field ->
              val isTrainingThis =
                voiceState.isListening &&
                  (voiceState.activeTarget as? VoiceTarget.TrainField)?.field == field
              val aliases = activeProfile.aliasesForField(field)
              val samplePhrase = "Enter ${field.columnHeader.lowercase()}"
              TrainingItemRow(
                title = field.columnHeader,
                promptHint = "Say: \"$samplePhrase\"",
                aliases = aliases,
                isRecording = isTrainingThis,
                onSpeakClick = { onTrainField(field) },
                onRemoveAlias = onRemoveFieldAlias,
              )
              if (idx < orderedFields.lastIndex) {
                HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
              }
            }
          }
        }

        // Manual custom spoken phrase fallback (great when testing or adding shorthand!)
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Or map a custom spoken phrase manually",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(
                TradeField.ENTRY_PRICE,
                TradeField.STOP_LOSS,
                TradeField.TARGET,
                TradeField.EXIT_PRICE,
                TradeField.POSITION_SIZE,
                TradeField.CONTEXT,
              ).forEach { field ->
                val selected = customAliasTargetField == field
                Surface(
                  onClick = { customAliasTargetField = field },
                  shape = RoundedCornerShape(6.dp),
                  color =
                    if (selected) gnomeColors.infoBlueTint
                    else MaterialTheme.colorScheme.surface,
                  border =
                    BorderStroke(
                      1.dp,
                      if (selected) MaterialTheme.colorScheme.primary else gnomeColors.cardBorder,
                    ),
                ) {
                  Text(
                    text = field.columnHeader,
                    style = MaterialTheme.typography.labelSmall,
                    color =
                      if (selected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OutlinedTextField(
                value = customAliasText,
                onValueChange = { customAliasText = it },
                placeholder = { Text("e.g. enter buy rate", style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f),
              )
              Button(
                onClick = {
                  if (customAliasText.isNotBlank()) {
                    onAddManualFieldAlias(customAliasTargetField, customAliasText)
                    customAliasText = ""
                  }
                },
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Add,
                  contentDescription = "Add alias",
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss, shape = RoundedCornerShape(8.dp)) {
        Text("Done")
      }
    },
    dismissButton = {
      TextButton(onClick = onResetProfile) {
        Text("Reset Profile")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainingItemRow(
  title: String,
  promptHint: String,
  aliases: List<String>,
  isRecording: Boolean,
  onSpeakClick: () -> Unit,
  onRemoveAlias: (String) -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = promptHint,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Button(
        onClick = onSpeakClick,
        shape = RoundedCornerShape(8.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor =
              if (isRecording) gnomeColors.shortRed else MaterialTheme.colorScheme.primary,
          ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Icon(
          imageVector = if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
          contentDescription = "Train $title",
          modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = if (isRecording) "Stop" else "Speak",
          style = MaterialTheme.typography.labelMedium,
        )
      }
    }

    if (aliases.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        aliases.forEach { alias ->
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = gnomeColors.longContainer,
            border = BorderStroke(1.dp, gnomeColors.longGreen.copy(alpha = 0.4f)),
          ) {
            Row(
              modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = alias,
                style =
                  MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = gnomeColors.longGreen,
              )
              IconButton(
                onClick = { onRemoveAlias(alias) },
                modifier = Modifier.size(20.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = "Remove $alias",
                  modifier = Modifier.size(12.dp),
                  tint = gnomeColors.longGreen,
                )
              }
            }
          }
        }
      }
    }
  }
}
