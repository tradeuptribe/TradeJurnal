package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.StorageMode
import com.example.model.CumulativePerformancePoint
import com.example.model.DashboardCalculator
import com.example.model.DashboardSummary
import com.example.model.SyncStatus
import com.example.model.TradeEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGnomeColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun DashboardSection(
  trades: List<TradeEntry>,
  sheetName: String,
  storageMode: StorageMode = StorageMode.GOOGLE_SHEETS,
  isGoogleAuthorized: Boolean,
  syncStatus: SyncStatus,
  onPullFromSheet: () -> Unit,
  onConnectSheet: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gnomeColors = LocalGnomeColors.current
  val summary: DashboardSummary = remember(trades) { DashboardCalculator.compute(trades) }
  var selectedPointIdx by remember(summary.cumulativeSeries.size) {
    mutableStateOf(
      if (summary.cumulativeSeries.isNotEmpty()) summary.cumulativeSeries.lastIndex else null
    )
  }

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp)
        .testTag("dashboard_section"),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Sheet Source & Refresh Strip
    GnomeBoxedCard {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        val isCsv = storageMode == StorageMode.OFFLINE_CSV
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (isCsv) "Offline CSV Analytics" else "Sheet Analytics",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              "$sheetName • ${summary.closedTrades} closed / ${summary.totalRows} total",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = {
            if (isCsv || isGoogleAuthorized) onPullFromSheet() else onConnectSheet()
          },
          enabled = syncStatus !is SyncStatus.Syncing,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, gnomeColors.cardBorder),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("dashboard_refresh_button"),
        ) {
          Icon(
            imageVector =
              if (isCsv || isGoogleAuthorized) Icons.Outlined.Refresh
              else Icons.Outlined.CloudDownload,
            contentDescription = "Refresh dashboard from database",
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              when {
                isCsv -> "Reload CSV"
                isGoogleAuthorized -> "Sync Sheet"
                else -> "Database"
              },
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }

    // 2. Hero Metrics: Total P/L & Win/Loss Ratio
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Total P/L Card
      GnomeBoxedCard(modifier = Modifier.weight(1f).testTag("dashboard_total_pnl_card")) {
        val isPositive = summary.totalPnL >= 0.0
        val pnlColor =
          when {
            summary.closedTrades == 0 -> MaterialTheme.colorScheme.onSurface
            isPositive -> gnomeColors.longGreen
            else -> gnomeColors.shortRed
          }
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector =
                if (isPositive) Icons.AutoMirrored.Outlined.TrendingUp
                else Icons.AutoMirrored.Outlined.TrendingDown,
              contentDescription = null,
              tint = pnlColor,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "Total P/L",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text =
              if (summary.closedTrades == 0) "—"
              else formatSignedAmount(summary.totalPnL),
            style =
              MaterialTheme.typography.titleLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            color = pnlColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              if (summary.closedTrades == 0) "No closed trades yet"
              else "Net pts: ${formatSignedAmount(summary.totalPoints)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Win / Loss Ratio Card
      GnomeBoxedCard(modifier = Modifier.weight(1f).testTag("dashboard_win_loss_card")) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "Win / Loss Ratio",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = summary.winLossRatioLabel,
            style =
              MaterialTheme.typography.titleLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          // Visual Win / Loss ratio bar
          if (summary.closedTrades > 0) {
            val winFraction =
              (summary.wins.toFloat() / summary.closedTrades.toFloat()).coerceIn(0f, 1f)
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .height(6.dp)
                  .clip(RoundedCornerShape(3.dp))
                  .background(gnomeColors.shortContainer),
            ) {
              if (winFraction > 0f) {
                Box(
                  modifier =
                    Modifier.fillMaxWidth(winFraction)
                      .fillMaxHeight()
                      .background(gnomeColors.longGreen)
                )
              }
            }
          }

          Text(
            text =
              String.format(
                Locale.US,
                "%dW / %dL • %.1f%% Win",
                summary.wins,
                summary.losses,
                summary.winRatePercent,
              ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // 3. Secondary KPI Strip
    GnomeBoxedCard {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        MiniStatColumn(
          label = "Profit Factor",
          value = summary.profitFactorLabel,
          modifier = Modifier.weight(1f),
        )
        MiniStatColumn(
          label = "Avg Win",
          value = if (summary.wins > 0) formatSignedAmount(summary.avgWin) else "—",
          valueColor = if (summary.wins > 0) gnomeColors.longGreen else null,
          modifier = Modifier.weight(1f),
        )
        MiniStatColumn(
          label = "Avg Loss",
          value = if (summary.losses > 0) formatSignedAmount(summary.avgLoss) else "—",
          valueColor = if (summary.losses > 0) gnomeColors.shortRed else null,
          modifier = Modifier.weight(1f),
        )
        MiniStatColumn(
          label = "Open",
          value = summary.openTrades.toString(),
          modifier = Modifier.weight(0.7f),
        )
      }
    }

    // 4. Cumulative Performance Line Chart Card
    GnomeBoxedCard(modifier = Modifier.testTag("dashboard_cumulative_chart_card")) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
              imageVector = Icons.AutoMirrored.Outlined.ShowChart,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "Cumulative Performance",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          if (summary.cumulativeSeries.isNotEmpty()) {
            val lastCum = summary.cumulativeSeries.last().cumulativePnL
            Text(
              text = formatSignedAmount(lastCum),
              style =
                MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
              color = if (lastCum >= 0) gnomeColors.longGreen else gnomeColors.shortRed,
            )
          }
        }

        if (summary.cumulativeSeries.isEmpty()) {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text =
                "Enter EntryPrice and ExitPrice on at least one trade to plot cumulative performance over time.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(20.dp),
            )
          }
        } else {
          CumulativePerformanceLineChart(
            points = summary.cumulativeSeries,
            selectedIndex = selectedPointIdx,
            onSelectIndex = { selectedPointIdx = it },
          )

          val inspected =
            selectedPointIdx?.let { summary.cumulativeSeries.getOrNull(it) }
              ?: summary.cumulativeSeries.last()
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, gnomeColors.cardBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column {
                Text(
                  text =
                    "Trade #${inspected.tradeNo} • ${inspected.instrument} (${inspected.direction})",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = inspected.date.ifBlank { "No date" },
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Column(horizontalAlignment = Alignment.End) {
                Text(
                  text = "Trade: ${formatSignedAmount(inspected.tradePnL)}",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                    if (inspected.tradePnL >= 0) gnomeColors.longGreen else gnomeColors.shortRed,
                )
                Text(
                  text = "Cum: ${formatSignedAmount(inspected.cumulativePnL)}",
                  style =
                    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color =
                    if (inspected.cumulativePnL >= 0) gnomeColors.longGreen
                    else gnomeColors.shortRed,
                )
              }
            }
          }

          // Quick trade-point selector chips
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            summary.cumulativeSeries.forEachIndexed { idx, pt ->
              val isSel = idx == selectedPointIdx
              Surface(
                onClick = { selectedPointIdx = idx },
                shape = RoundedCornerShape(6.dp),
                color =
                  if (isSel) gnomeColors.infoBlueTint
                  else MaterialTheme.colorScheme.surfaceVariant,
                border =
                  BorderStroke(
                    1.dp,
                    if (isSel) MaterialTheme.colorScheme.primary else gnomeColors.cardBorder,
                  ),
              ) {
                Text(
                  text = "#${pt.tradeNo}",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                    if (isSel) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }
      }
    }

    // 5. Instrument Breakdown Card
    if (summary.instrumentBreakdown.isNotEmpty()) {
      GnomeBoxedCard {
        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Performance by Instrument",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          )
          HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)

          summary.instrumentBreakdown.forEachIndexed { idx, item ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column {
                Text(
                  text = item.instrument,
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    String.format(
                      Locale.US,
                      "%d trades • %dW / %dL (%.0f%%)",
                      item.tradesCount,
                      item.wins,
                      item.losses,
                      item.winRatePercent,
                    ),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Text(
                text = formatSignedAmount(item.totalPnL),
                style =
                  MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                  ),
                color = if (item.totalPnL >= 0) gnomeColors.longGreen else gnomeColors.shortRed,
              )
            }
            if (idx < summary.instrumentBreakdown.lastIndex) {
              HorizontalDivider(thickness = 1.dp, color = gnomeColors.divider)
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun MiniStatColumn(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  valueColor: Color? = null,
) {
  Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = value,
      style =
        MaterialTheme.typography.titleSmall.copy(
          fontFamily = JetBrainsMonoFontFamily,
          fontWeight = FontWeight.SemiBold,
        ),
      color = valueColor ?: MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CumulativePerformanceLineChart(
  points: List<CumulativePerformancePoint>,
  selectedIndex: Int?,
  onSelectIndex: (Int) -> Unit,
) {
  val gnomeColors = LocalGnomeColors.current
  val finalValue = points.last().cumulativePnL
  val lineColor = if (finalValue >= 0.0) gnomeColors.longGreen else gnomeColors.shortRed
  val gridColor = gnomeColors.divider
  val primaryColor = MaterialTheme.colorScheme.primary
  val surfaceColor = MaterialTheme.colorScheme.surface
  val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

  val rawMin = minOf(0.0, points.minOf { it.cumulativePnL })
  val rawMax = maxOf(0.0, points.maxOf { it.cumulativePnL })
  val span = (rawMax - rawMin).let { if (it < 1e-6) 100.0 else it }
  val paddedMin = rawMin - span * 0.08
  val paddedMax = rawMax + span * 0.08
  val totalRange = (paddedMax - paddedMin).coerceAtLeast(1.0)

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().height(190.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Y-Axis labels
      Column(
        modifier = Modifier.fillMaxHeight().padding(end = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End,
      ) {
        Text(
          text = formatCompactAmount(paddedMax),
          style = MaterialTheme.typography.labelSmall,
          color = mutedColor,
        )
        Text(
          text = "0",
          style = MaterialTheme.typography.labelSmall,
          color = mutedColor,
        )
        Text(
          text = formatCompactAmount(paddedMin),
          style = MaterialTheme.typography.labelSmall,
          color = mutedColor,
        )
      }

      // Interactive Compose Canvas
      Canvas(
        modifier =
          Modifier.weight(1f)
            .fillMaxHeight()
            .pointerInput(points) {
              detectTapGestures { tapOffset ->
                if (points.isEmpty()) return@detectTapGestures
                val usableW = (size.width - 24f).coerceAtLeast(1f)
                val step = if (points.size == 1) 0f else usableW / (points.size - 1)
                val nearestIdx =
                  if (points.size == 1) 0
                  else ((tapOffset.x - 12f) / step).let { kotlin.math.round(it).toInt() }
                    .coerceIn(0, points.lastIndex)
                onSelectIndex(nearestIdx)
              }
            }
            .testTag("cumulative_line_chart_canvas"),
      ) {
        val padH = 12.dp.toPx()
        val padV = 12.dp.toPx()
        val chartW = (size.width - padH * 2).coerceAtLeast(1f)
        val chartH = (size.height - padV * 2).coerceAtLeast(1f)

        fun yFor(value: Double): Float {
          val ratio = ((value - paddedMin) / totalRange).toFloat().coerceIn(0f, 1f)
          return padV + chartH * (1f - ratio)
        }

        fun xFor(index: Int): Float {
          if (points.size <= 1) return padH + chartW / 2f
          return padH + (index.toFloat() / (points.size - 1).toFloat()) * chartW
        }

        // Top & bottom subtle gridlines
        drawLine(
          color = gridColor,
          start = Offset(padH, padV),
          end = Offset(padH + chartW, padV),
          strokeWidth = 1.dp.toPx(),
        )
        drawLine(
          color = gridColor,
          start = Offset(padH, padV + chartH),
          end = Offset(padH + chartW, padV + chartH),
          strokeWidth = 1.dp.toPx(),
        )

        // Zero baseline (dashed)
        val zeroY = yFor(0.0)
        drawLine(
          color = mutedColor.copy(alpha = 0.55f),
          start = Offset(padH, zeroY),
          end = Offset(padH + chartW, zeroY),
          strokeWidth = 1.2.dp.toPx(),
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        )

        val coords = points.mapIndexed { i, pt -> Offset(xFor(i), yFor(pt.cumulativePnL)) }

        if (coords.size >= 2) {
          val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 1 until coords.size) {
              lineTo(coords[i].x, coords[i].y)
            }
          }

          val fillPath =
            Path().apply {
              moveTo(coords.first().x, zeroY)
              for (pt in coords) {
                lineTo(pt.x, pt.y)
              }
              lineTo(coords.last().x, zeroY)
              close()
            }

          drawPath(
            path = fillPath,
            brush =
              Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.24f), lineColor.copy(alpha = 0.02f)),
                startY = padV,
                endY = padV + chartH,
              ),
          )

          drawPath(
            path = linePath,
            color = lineColor,
            style =
              Stroke(
                width = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              ),
          )
        } else if (coords.size == 1) {
          drawLine(
            color = lineColor,
            start = Offset(padH, zeroY),
            end = coords.first(),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }

        // Data points
        coords.forEachIndexed { idx, offset ->
          val isSelected = idx == selectedIndex
          val ptColor = if (points[idx].tradePnL >= 0) gnomeColors.longGreen else gnomeColors.shortRed
          if (isSelected) {
            drawLine(
              color = primaryColor.copy(alpha = 0.35f),
              start = Offset(offset.x, padV),
              end = Offset(offset.x, padV + chartH),
              strokeWidth = 1.dp.toPx(),
            )
            drawCircle(color = primaryColor, radius = 6.5.dp.toPx(), center = offset)
            drawCircle(color = surfaceColor, radius = 3.dp.toPx(), center = offset)
          } else {
            drawCircle(color = ptColor, radius = 3.8.dp.toPx(), center = offset)
            drawCircle(color = surfaceColor, radius = 1.5.dp.toPx(), center = offset)
          }
        }
      }
    }

    // X-Axis range caption
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 42.dp, top = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      val first = points.first()
      val last = points.last()
      Text(
        text = "#${first.tradeNo}${if (first.date.isNotBlank()) " (${first.date})" else ""}",
        style = MaterialTheme.typography.labelSmall,
        color = mutedColor,
      )
      if (points.size > 1) {
        Text(
          text = "#${last.tradeNo}${if (last.date.isNotBlank()) " (${last.date})" else ""}",
          style = MaterialTheme.typography.labelSmall,
          color = mutedColor,
        )
      }
    }
  }
}

private fun formatSignedAmount(value: Double): String {
  val sign = if (value > 0.0) "+" else if (value < 0.0) "-" else ""
  val absVal = abs(value)
  return if (absVal >= 1000.0 && absVal % 1.0 == 0.0) {
    String.format(Locale.US, "%s%.0f", sign, absVal)
  } else {
    String.format(Locale.US, "%s%.2f", sign, absVal)
  }
}

private fun formatCompactAmount(value: Double): String {
  val absVal = abs(value)
  val sign = if (value < 0) "-" else ""
  return when {
    absVal >= 100000.0 -> String.format(Locale.US, "%s%.1fL", sign, absVal / 100000.0)
    absVal >= 1000.0 -> String.format(Locale.US, "%s%.1fk", sign, absVal / 1000.0)
    else -> String.format(Locale.US, "%s%.0f", sign, absVal)
  }
}
