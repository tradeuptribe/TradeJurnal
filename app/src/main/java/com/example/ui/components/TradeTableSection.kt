package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.TradeEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors

private data class SheetColumnSpec(
  val title: String,
  val width: Dp,
  val monospace: Boolean = false,
  val valueSelector: (TradeEntry) -> String,
)

private val sheetColumns =
  listOf(
    SheetColumnSpec("Trade No", 84.dp, monospace = true) { it.tradeNo },
    SheetColumnSpec("Date", 110.dp, monospace = true) { it.date },
    SheetColumnSpec("Day", 104.dp) { it.day },
    SheetColumnSpec("Instrument", 120.dp) { it.instrument },
    SheetColumnSpec("Direction", 92.dp) { it.direction },
    SheetColumnSpec("Entry Time", 96.dp, monospace = true) { it.entryTime },
    SheetColumnSpec("Exit Time", 96.dp, monospace = true) { it.exitTime },
    SheetColumnSpec("EntryPrice", 104.dp, monospace = true) { it.entryPrice },
    SheetColumnSpec("ExitPrice", 104.dp, monospace = true) { it.exitPrice },
    SheetColumnSpec("StopLoss", 104.dp, monospace = true) { it.stopLoss },
    SheetColumnSpec("Position Size", 112.dp, monospace = true) { it.positionSize },
    SheetColumnSpec("Target", 104.dp, monospace = true) { it.target },
    SheetColumnSpec("Context", 280.dp) { it.context },
    SheetColumnSpec("Trade Review", 240.dp) { it.tradeReview },
  )

@Composable
fun TradeTableSection(
  trades: List<TradeEntry>,
  selectedIndex: Int,
  sheetName: String,
  onSelectTrade: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val gnomeColors = LocalGnomeColors.current
  val horizontalScroll = rememberScrollState()

  Column(
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.TableChart,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = sheetName,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = "Tap any row to edit",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Surface(
      modifier = Modifier.fillMaxWidth().weight(1f).testTag("sheet_table_container"),
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, gnomeColors.cardBorder),
    ) {
      if (trades.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "No trade rows yet. Tap New Trade or say \"New trade\" to start.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        Column(modifier = Modifier.horizontalScroll(horizontalScroll)) {
          // Table Header Row
          Row(
            modifier =
              Modifier.background(gnomeColors.headerBarBg).height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier.width(42.dp).padding(vertical = 10.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "Sync",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            VerticalDivider(thickness = 1.dp, color = gnomeColors.divider)

            sheetColumns.forEach { col ->
              Text(
                text = col.title,
                style =
                  MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(col.width).padding(horizontal = 10.dp, vertical = 10.dp),
              )
              VerticalDivider(thickness = 1.dp, color = gnomeColors.divider)
            }
          }

          HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)

          // Table Data Rows
          LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(trades, key = { idx, item -> "${item.localId}_$idx" }) { index, entry ->
              val isSelected = index == selectedIndex
              val rowBg =
                if (isSelected) gnomeColors.infoBlueTint
                else MaterialTheme.colorScheme.surface

              Row(
                modifier =
                  Modifier.background(rowBg)
                    .height(IntrinsicSize.Min)
                    .clickable { onSelectTrade(index) }
                    .testTag("sheet_row_$index"),
                verticalAlignment = Alignment.Top,
              ) {
                Box(
                  modifier = Modifier.width(42.dp).fillMaxHeight().padding(top = 12.dp),
                  contentAlignment = Alignment.TopCenter,
                ) {
                  Box(
                    modifier =
                      Modifier.size(8.dp)
                        .clip(CircleShape)
                        .background(
                          if (entry.isDirty || entry.sheetRowIndex == null)
                            gnomeColors.pendingAmber
                          else gnomeColors.longGreen
                        )
                  )
                }
                VerticalDivider(thickness = 1.dp, color = gnomeColors.divider)

                sheetColumns.forEach { col ->
                  val cellText = col.valueSelector(entry)
                  val isDirectionCol = col.title == "Direction"
                  val isShort =
                    cellText.equals(TradeEntry.DIRECTION_SHORT, ignoreCase = true)

                  Text(
                    text = cellText.ifBlank { "—" },
                    style =
                      if (col.monospace) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                      } else {
                        MaterialTheme.typography.bodySmall
                      },
                    color =
                      when {
                        cellText.isBlank() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        isDirectionCol && isShort -> gnomeColors.shortRed
                        isDirectionCol && !isShort -> gnomeColors.longGreen
                        else -> MaterialTheme.colorScheme.onSurface
                      },
                    // Auto-expand vertically for Context >200 chars and Trade Review!
                    maxLines = Int.MAX_VALUE,
                    modifier =
                      Modifier.width(col.width).padding(horizontal = 10.dp, vertical = 10.dp),
                  )
                  VerticalDivider(thickness = 1.dp, color = gnomeColors.divider)
                }
              }
              HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
            }
          }
        }
      }
    }
  }
}
