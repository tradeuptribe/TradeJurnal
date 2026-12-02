package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SheetConnectionConfig
import com.example.data.sheets.GoogleAuthManager
import com.example.data.sheets.OAuthMethod
import com.example.model.SyncStatus
import com.example.model.TradeEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors

@Composable
fun SheetConnectionDialog(
  config: SheetConnectionConfig,
  isAuthorized: Boolean,
  connectedEmail: String?,
  customOAuthClientId: String,
  authMethod: OAuthMethod,
  syncStatus: SyncStatus,
  onConnectClick: (customSheetInput: String?, customClientId: String?) -> Unit,
  onBrowserOAuthClick: (customClientId: String?, customSheetInput: String?) -> Unit,
  onPullClick: () -> Unit,
  onSwitchAccountClick: () -> Unit,
  onDismiss: () -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  var customSheetUrlOrId by remember(config.spreadsheetId) { mutableStateOf(config.spreadsheetId) }
  var oauthClientIdInput by remember(customOAuthClientId) { mutableStateOf(customOAuthClientId) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(14.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Text(
        text = "Google Sheets Database",
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            val authModeLabel =
              when {
                !isAuthorized -> "Not signed in"
                authMethod == OAuthMethod.PKCE_BROWSER -> "Browser OAuth 2.0 (PKCE)"
                authMethod == OAuthMethod.PLAY_SERVICES -> "Google Play Services"
                else -> "Authorized"
              }
            InfoRow("Target Sheet", TradeEntry.DEFAULT_SHEET_NAME)
            InfoRow("Tab Name", config.sheetTabTitle)
            InfoRow("Auth Mode", authModeLabel)
            InfoRow("Google Account", connectedEmail ?: if (isAuthorized) "Authorized" else "Not signed in")
            InfoRow(
              "Sheet ID",
              config.spreadsheetId.ifBlank { "Auto-find or create on connect" },
              monospace = true,
            )
            if (config.lastSyncTimestamp.isNotBlank()) {
              InfoRow("Last Synced", config.lastSyncTimestamp, monospace = true)
            }
          }
        }

        if (syncStatus is SyncStatus.Error) {
          val context = LocalContext.current
          val clipboard = LocalClipboardManager.current
          val pkg = context.packageName
          val sha1 = GoogleAuthManager.DEBUG_SHA1
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = gnomeColors.shortContainer,
            border = BorderStroke(1.dp, gnomeColors.shortRed.copy(alpha = 0.4f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = syncStatus.message,
                style = MaterialTheme.typography.bodySmall,
                color = gnomeColors.shortRed,
              )
              val isRegistrationIssue =
                syncStatus.message.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true) ||
                  syncStatus.message.contains("status 10", ignoreCase = true) ||
                  syncStatus.message.contains("Desktop OAuth", ignoreCase = true)
              if (isRegistrationIssue) {
                HorizontalDivider(thickness = 1.dp, color = gnomeColors.shortRed.copy(alpha = 0.2f))
                Text(
                  text =
                    "Option A (Native Play Services): Add an Android OAuth Client in GCP project ${GoogleAuthManager.GCP_PROJECT_ID}.\n" +
                      "Option B (No SHA-1 needed): Create a Desktop App OAuth Client ID and paste it below for Browser OAuth (PKCE).",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "Project: ${GoogleAuthManager.GCP_PROJECT_ID}\nPackage: $pkg\nSHA-1: $sha1",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedButton(
                  onClick = {
                    clipboard.setText(
                      AnnotatedString(
                        "Project: ${GoogleAuthManager.GCP_PROJECT_ID}\nPackage: $pkg\nSHA-1: $sha1"
                      )
                    )
                  },
                  shape = RoundedCornerShape(6.dp),
                  modifier = Modifier.testTag("copy_package_sha1_button"),
                ) {
                  Text("Copy Package & SHA-1")
                }
              }
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Optional: Desktop OAuth 2.0 Client ID (Browser PKCE)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = oauthClientIdInput,
            onValueChange = { oauthClientIdInput = it },
            placeholder = {
              Text("xxxx-yyyy.apps.googleusercontent.com")
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("oauth_client_id_input"),
          )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Optional: Link Specific Sheet URL or ID",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = customSheetUrlOrId,
            onValueChange = { customSheetUrlOrId = it },
            placeholder = {
              Text("Leave blank to auto-open Trade_Jurnal_TradeupTribe")
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("custom_sheet_input"),
          )
        }

        OutlinedButton(
          onClick = {
            onBrowserOAuthClick(
              oauthClientIdInput.trim().takeIf { it.isNotBlank() },
              customSheetUrlOrId.trim().takeIf { it.isNotBlank() },
            )
            onDismiss()
          },
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth().testTag("browser_oauth_button"),
        ) {
          Text("Browser OAuth (PKCE)")
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (config.spreadsheetId.isNotBlank()) {
            OutlinedButton(
              onClick = {
                onPullClick()
                onDismiss()
              },
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f).testTag("pull_rows_button"),
            ) {
              Text("Pull Rows")
            }
          }
          OutlinedButton(
            onClick = {
              onSwitchAccountClick()
              onDismiss()
            },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f).testTag("switch_account_button"),
          ) {
            Text("Switch Account")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConnectClick(
            customSheetUrlOrId.trim().takeIf { it.isNotBlank() },
            oauthClientIdInput.trim().takeIf { it.isNotBlank() },
          )
          onDismiss()
        },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.testTag("connect_sheets_button"),
      ) {
        Text(if (isAuthorized) "Reconnect & Sync" else "Connect Google Sheets")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("close_connection_dialog_button"),
      ) {
        Text("Close")
      }
    },
  )
}

@Composable
private fun InfoRow(label: String, value: String, monospace: Boolean = false) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style =
        if (monospace) {
          MaterialTheme.typography.labelSmall
        } else {
          MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
        },
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
fun VoiceCommandsDialog(onDismiss: () -> Unit) {
  val gnomeColors = LocalGnomeColors.current
  val examples =
    listOf(
      "New trade" to "Creates a new row in the journal & Google Sheet",
      "Next trade / Previous trade" to "Navigates between trade rows",
      "Upload / Sync to sheet" to "Uploads all changes & triggers sync status check",
      "Enter entry price 25600" to "Fills EntryPrice with 25600",
      "Enter stop loss 25450" to "Fills StopLoss with 25450",
      "Enter target 25800" to "Fills Target with 25800",
      "Enter exit price 25720" to "Fills ExitPrice with 25720",
      "Enter position size 75" to "Fills Position Size with 75",
      "Enter instrument Bank Nifty" to "Sets Instrument (default NIFTY 50)",
      "Enter direction Long / Short" to "Sets trade bias (Long or Short)",
      "Enter entry time 9 35" to "Sets Entry Time (or say 'now')",
      "Enter context <your notes...>" to "Sets Context (use 'Add context ...' to append)",
      "Enter trade review <reflection...>" to "Updates Trade Review",
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(14.dp),
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Text(
        text = "Voice Command Keywords",
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Speak single commands or combine fields in one sentence, e.g. \"New trade instrument Nifty 50 direction long entry price 24350 stop loss 24300\".",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            examples.forEachIndexed { idx, (phrase, desc) ->
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                  text = "\"$phrase\"",
                  style =
                    MaterialTheme.typography.labelMedium.copy(
                      fontFamily = JetBrainsMonoFontFamily,
                      fontWeight = FontWeight.SemiBold,
                    ),
                  color = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = desc,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (idx < examples.lastIndex) {
                HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss, shape = RoundedCornerShape(8.dp)) {
        Text("Got it")
      }
    },
  )
}
