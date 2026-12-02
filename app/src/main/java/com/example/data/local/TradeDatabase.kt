package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [TradeEntity::class], version = 1, exportSchema = false)
abstract class TradeDatabase : RoomDatabase() {
  abstract fun tradeDao(): TradeDao

  companion object {
    @Volatile private var instance: TradeDatabase? = null

    fun getInstance(context: Context): TradeDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                TradeDatabase::class.java,
                "tradeup_tribe_tradebook.db",
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
