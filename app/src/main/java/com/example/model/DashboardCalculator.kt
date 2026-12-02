package com.example.model

import java.util.Locale
import kotlin.math.abs

data class CumulativePerformancePoint(
  val index: Int,
  val tradeNo: String,
  val date: String,
  val instrument: String,
  val direction: String,
  val tradePnL: Double,
  val pointsDelta: Double,
  val cumulativePnL: Double,
)

data class InstrumentPerformance(
  val instrument: String,
  val tradesCount: Int,
  val wins: Int,
  val losses: Int,
  val totalPnL: Double,
) {
  val winRatePercent: Double
    get() = if (tradesCount > 0) (wins.toDouble() / tradesCount.toDouble()) * 100.0 else 0.0
}

data class DashboardSummary(
  val totalRows: Int = 0,
  val closedTrades: Int = 0,
  val openTrades: Int = 0,
  val totalPnL: Double = 0.0,
  val totalPoints: Double = 0.0,
  val wins: Int = 0,
  val losses: Int = 0,
  val breakevens: Int = 0,
  val winRatePercent: Double = 0.0,
  val winLossRatioLabel: String = "—",
  val profitFactorLabel: String = "—",
  val avgWin: Double = 0.0,
  val avgLoss: Double = 0.0,
  val bestTradePnL: Double? = null,
  val worstTradePnL: Double? = null,
  val cumulativeSeries: List<CumulativePerformancePoint> = emptyList(),
  val instrumentBreakdown: List<InstrumentPerformance> = emptyList(),
)

object DashboardCalculator {

  fun compute(trades: List<TradeEntry>): DashboardSummary {
    if (trades.isEmpty()) return DashboardSummary()

    var closedCount = 0
    var openCount = 0
    var totalPnL = 0.0
    var totalPoints = 0.0
    var wins = 0
    var losses = 0
    var breakevens = 0
    var grossProfit = 0.0
    var grossLoss = 0.0
    var bestPnL: Double? = null
    var worstPnL: Double? = null

    val cumulativePoints = mutableListOf<CumulativePerformancePoint>()
    val byInstrument = linkedMapOf<String, MutableList<Pair<Double, Boolean>>>()

    // Sort chronologically when dates are present, falling back to original sheet row order
    val orderedTrades =
      trades.withIndex().sortedWith(
        compareBy<IndexedValue<TradeEntry>>(
            { it.value.date.ifBlank { "9999-99-99" } },
            { it.value.entryTime.ifBlank { "99:99" } },
            { it.index },
          )
      )

    var runningCumulative = 0.0

    for ((displayIdx, indexed) in orderedTrades.withIndex()) {
      val trade = indexed.value
      val entry = parseNumber(trade.entryPrice)
      val exit = parseNumber(trade.exitPrice)
      if (entry == null || exit == null) {
        openCount++
        continue
      }

      closedCount++
      val isShort = trade.direction.equals(TradeEntry.DIRECTION_SHORT, ignoreCase = true)
      val pointsDelta = if (isShort) entry - exit else exit - entry
      val qty = parseQuantityMultiplier(trade.positionSize)
      val tradePnL = pointsDelta * qty

      totalPoints += pointsDelta
      totalPnL += tradePnL
      runningCumulative += tradePnL

      when {
        tradePnL > 0.0001 -> {
          wins++
          grossProfit += tradePnL
        }
        tradePnL < -0.0001 -> {
          losses++
          grossLoss += abs(tradePnL)
        }
        else -> breakevens++
      }

      if (bestPnL == null || tradePnL > bestPnL) bestPnL = tradePnL
      if (worstPnL == null || tradePnL < worstPnL) worstPnL = tradePnL

      cumulativePoints.add(
        CumulativePerformancePoint(
          index = displayIdx,
          tradeNo = trade.tradeNo.ifBlank { (indexed.index + 1).toString() },
          date = trade.date,
          instrument = trade.instrument.ifBlank { TradeEntry.DEFAULT_INSTRUMENT },
          direction = trade.direction.ifBlank { TradeEntry.DIRECTION_LONG },
          tradePnL = tradePnL,
          pointsDelta = pointsDelta,
          cumulativePnL = runningCumulative,
        )
      )

      val instKey = trade.instrument.ifBlank { TradeEntry.DEFAULT_INSTRUMENT }.uppercase(Locale.US)
      val list = byInstrument.getOrPut(instKey) { mutableListOf() }
      list.add(tradePnL to (tradePnL > 0.0001))
    }

    val winRate =
      if (closedCount > 0) (wins.toDouble() / closedCount.toDouble()) * 100.0 else 0.0

    val winLossRatioLabel =
      when {
        closedCount == 0 -> "—"
        losses == 0 && wins > 0 -> "$wins:0 (∞)"
        wins == 0 && losses > 0 -> "0:$losses (0.00)"
        wins == 0 && losses == 0 -> "0:0"
        else -> String.format(Locale.US, "%.2f : 1", wins.toDouble() / losses.toDouble())
      }

    val profitFactorLabel =
      when {
        closedCount == 0 -> "—"
        grossLoss == 0.0 && grossProfit > 0.0 -> "∞"
        grossLoss == 0.0 -> "0.00"
        else -> String.format(Locale.US, "%.2f", grossProfit / grossLoss)
      }

    val avgWin = if (wins > 0) grossProfit / wins else 0.0
    val avgLoss = if (losses > 0) -(grossLoss / losses) else 0.0

    val instrumentBreakdown =
      byInstrument.entries
        .map { (inst, items) ->
          val instWins = items.count { it.second }
          val instLosses = items.count { !it.second && it.first < -0.0001 }
          InstrumentPerformance(
            instrument = inst,
            tradesCount = items.size,
            wins = instWins,
            losses = instLosses,
            totalPnL = items.sumOf { it.first },
          )
        }
        .sortedByDescending { it.totalPnL }

    return DashboardSummary(
      totalRows = trades.size,
      closedTrades = closedCount,
      openTrades = openCount,
      totalPnL = totalPnL,
      totalPoints = totalPoints,
      wins = wins,
      losses = losses,
      breakevens = breakevens,
      winRatePercent = winRate,
      winLossRatioLabel = winLossRatioLabel,
      profitFactorLabel = profitFactorLabel,
      avgWin = avgWin,
      avgLoss = avgLoss,
      bestTradePnL = bestPnL,
      worstTradePnL = worstPnL,
      cumulativeSeries = cumulativePoints,
      instrumentBreakdown = instrumentBreakdown,
    )
  }

  internal fun parseNumber(raw: String): Double? {
    val cleaned = raw.replace(",", "").trim()
    if (cleaned.isEmpty()) return null
    return cleaned.toDoubleOrNull()
  }

  internal fun parseQuantityMultiplier(positionSize: String): Double {
    val cleaned = positionSize.replace(",", "").trim()
    if (cleaned.isEmpty()) return 1.0
    val match = Regex("-?\\d+(?:\\.\\d+)?").find(cleaned) ?: return 1.0
    val parsed = match.value.toDoubleOrNull() ?: return 1.0
    return if (parsed > 0.0) parsed else 1.0
  }
}
