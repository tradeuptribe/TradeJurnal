package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeDao {
  @Query("SELECT * FROM trades ORDER BY localId ASC")
  fun observeAllTrades(): Flow<List<TradeEntity>>

  @Query("SELECT * FROM trades ORDER BY localId ASC")
  suspend fun getAllTrades(): List<TradeEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertTrade(entity: TradeEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(entities: List<TradeEntity>): List<Long>

  @Update suspend fun updateTrade(entity: TradeEntity)

  @Query("DELETE FROM trades WHERE localId = :localId")
  suspend fun deleteById(localId: Long)

  @Query("DELETE FROM trades") suspend fun deleteAll()
}
