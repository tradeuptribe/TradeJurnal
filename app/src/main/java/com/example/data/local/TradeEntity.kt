package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.TradeEntry

@Entity(tableName = "trades")
data class TradeEntity(
  @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
  val sheetRowIndex: Int? = null,
  val tradeNo: String = "",
  val date: String = "",
  val day: String = "",
  val instrument: String = TradeEntry.DEFAULT_INSTRUMENT,
  val direction: String = TradeEntry.DIRECTION_LONG,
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
  fun toDomain(): TradeEntry =
    TradeEntry(
      localId = localId,
      sheetRowIndex = sheetRowIndex,
      tradeNo = tradeNo,
      date = date,
      day = day,
      instrument = instrument,
      direction = direction,
      entryTime = entryTime,
      exitTime = exitTime,
      entryPrice = entryPrice,
      exitPrice = exitPrice,
      stopLoss = stopLoss,
      positionSize = positionSize,
      target = target,
      context = context,
      tradeReview = tradeReview,
      isDirty = isDirty,
      lastUpdatedMillis = lastUpdatedMillis,
    )

  companion object {
    fun fromDomain(entry: TradeEntry): TradeEntity =
      TradeEntity(
        localId = entry.localId,
        sheetRowIndex = entry.sheetRowIndex,
        tradeNo = entry.tradeNo,
        date = entry.date,
        day = entry.day,
        instrument = entry.instrument,
        direction = entry.direction,
        entryTime = entry.entryTime,
        exitTime = entry.exitTime,
        entryPrice = entry.entryPrice,
        exitPrice = entry.exitPrice,
        stopLoss = entry.stopLoss,
        positionSize = entry.positionSize,
        target = entry.target,
        context = entry.context,
        tradeReview = entry.tradeReview,
        isDirty = entry.isDirty,
        lastUpdatedMillis = entry.lastUpdatedMillis,
      )
  }
}
