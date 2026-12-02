package com.example.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

enum class TradeField(val columnHeader: String) {
  TRADE_NO("Trade No"),
  DATE("Date"),
  DAY("Day"),
  INSTRUMENT("Instrument"),
  DIRECTION("Direction"),
  ENTRY_TIME("Entry Time"),
  EXIT_TIME("Exit Time"),
  ENTRY_PRICE("EntryPrice"),
  EXIT_PRICE("ExitPrice"),
  STOP_LOSS("StopLoss"),
  POSITION_SIZE("Position Size"),
  TARGET("Target"),
  CONTEXT("Context"),
  TRADE_REVIEW("Trade Review"),
}

data class TradeEntry(
  val localId: Long = 0L,
  val sheetRowIndex: Int? = null,
  val tradeNo: String = "",
  val date: String = "",
  val day: String = "",
  val instrument: String = DEFAULT_INSTRUMENT,
  val direction: String = DIRECTION_LONG,
  val entryTime: String = "",
  val exitTime: String = "",
  val entryPrice: String = "",
  val exitPrice: String = "",
  val stopLoss: String = "",
  val positionSize: String = "",
  val target: String = "",
  val context: String = "",
  val tradeReview: String = "",
  val isDirty: Boolean = true,
  val lastUpdatedMillis: Long = System.currentTimeMillis(),
) {
  fun toSheetRow(): List<String> =
    listOf(
      tradeNo,
      date,
      day,
      instrument,
      direction,
      entryTime,
      exitTime,
      entryPrice,
      exitPrice,
      stopLoss,
      positionSize,
      target,
      context,
      tradeReview,
    )

  fun getField(field: TradeField): String =
    when (field) {
      TradeField.TRADE_NO -> tradeNo
      TradeField.DATE -> date
      TradeField.DAY -> day
      TradeField.INSTRUMENT -> instrument
      TradeField.DIRECTION -> direction
      TradeField.ENTRY_TIME -> entryTime
      TradeField.EXIT_TIME -> exitTime
      TradeField.ENTRY_PRICE -> entryPrice
      TradeField.EXIT_PRICE -> exitPrice
      TradeField.STOP_LOSS -> stopLoss
      TradeField.POSITION_SIZE -> positionSize
      TradeField.TARGET -> target
      TradeField.CONTEXT -> context
      TradeField.TRADE_REVIEW -> tradeReview
    }

  fun withField(field: TradeField, value: String): TradeEntry =
    when (field) {
      TradeField.TRADE_NO -> copy(tradeNo = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.DATE -> {
        val derivedDay = deriveDayFromDate(value).ifBlank { day }
        copy(date = value, day = derivedDay, isDirty = true, lastUpdatedMillis = nowMillis())
      }
      TradeField.DAY -> copy(day = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.INSTRUMENT ->
        copy(instrument = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.DIRECTION ->
        copy(direction = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.ENTRY_TIME ->
        copy(entryTime = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.EXIT_TIME ->
        copy(exitTime = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.ENTRY_PRICE ->
        copy(entryPrice = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.EXIT_PRICE ->
        copy(exitPrice = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.STOP_LOSS ->
        copy(stopLoss = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.POSITION_SIZE ->
        copy(positionSize = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.TARGET -> copy(target = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.CONTEXT -> copy(context = value, isDirty = true, lastUpdatedMillis = nowMillis())
      TradeField.TRADE_REVIEW ->
        copy(tradeReview = value, isDirty = true, lastUpdatedMillis = nowMillis())
    }

  fun computePointsDelta(): Double? {
    val entry = entryPrice.toDoubleOrNull() ?: return null
    val exit = exitPrice.toDoubleOrNull() ?: return null
    return if (direction.equals(DIRECTION_SHORT, ignoreCase = true)) {
      entry - exit
    } else {
      exit - entry
    }
  }

  fun computeRiskReward(): String? {
    val entry = entryPrice.toDoubleOrNull() ?: return null
    val sl = stopLoss.toDoubleOrNull() ?: return null
    val tgt = target.toDoubleOrNull() ?: return null
    val risk = kotlin.math.abs(entry - sl)
    val reward = kotlin.math.abs(tgt - entry)
    if (risk <= 0.0) return null
    val ratio = reward / risk
    return String.format(Locale.US, "1:%.2f", ratio)
  }

  companion object {
    const val DEFAULT_SHEET_NAME = "Trade_Jurnal_TradeupTribe"
    const val DEFAULT_INSTRUMENT = "NIFTY 50"
    const val DIRECTION_LONG = "Long"
    const val DIRECTION_SHORT = "Short"

    val SHEET_HEADERS: List<String> = TradeField.entries.map { it.columnHeader }

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun nowMillis(): Long = System.currentTimeMillis()

    fun todayDateString(): String = LocalDate.now().format(dateFormatter)

    fun todayDayString(): String =
      LocalDate.now().dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    fun nowTimeString(): String = LocalTime.now().format(timeFormatter)

    fun deriveDayFromDate(dateText: String): String {
      val trimmed = dateText.trim()
      if (trimmed.isEmpty()) return ""
      val patterns = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "dd MMM yyyy", "MM/dd/yyyy")
      for (pattern in patterns) {
        try {
          val parsed = LocalDate.parse(trimmed, DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
          return parsed.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        } catch (_: Exception) {}
      }
      return ""
    }

    fun createNewTrade(nextTradeNumber: Int): TradeEntry {
      val today = todayDateString()
      val dayName = todayDayString()
      return TradeEntry(
        tradeNo = nextTradeNumber.toString(),
        date = today,
        day = dayName,
        instrument = DEFAULT_INSTRUMENT,
        direction = DIRECTION_LONG,
        entryTime = nowTimeString(),
        isDirty = true,
      )
    }

    fun fromSheetRow(rowIndex: Int, cells: List<String>): TradeEntry {
      fun cell(idx: Int): String = cells.getOrNull(idx)?.trim().orEmpty()
      return TradeEntry(
        sheetRowIndex = rowIndex,
        tradeNo = cell(0),
        date = cell(1),
        day = cell(2),
        instrument = cell(3).ifBlank { DEFAULT_INSTRUMENT },
        direction = cell(4).ifBlank { DIRECTION_LONG },
        entryTime = cell(5),
        exitTime = cell(6),
        entryPrice = cell(7),
        exitPrice = cell(8),
        stopLoss = cell(9),
        positionSize = cell(10),
        target = cell(11),
        context = cell(12),
        tradeReview = cell(13),
        isDirty = false,
      )
    }
  }
}

sealed class SyncStatus {
  data object Disconnected : SyncStatus()

  data object Idle : SyncStatus()

  data object PendingChanges : SyncStatus()

  data class Syncing(val message: String = "Syncing with Trade_Jurnal_TradeupTribe...") :
    SyncStatus()

  data class Success(val message: String, val timestamp: String) : SyncStatus()

  data class Error(val message: String) : SyncStatus()
}
