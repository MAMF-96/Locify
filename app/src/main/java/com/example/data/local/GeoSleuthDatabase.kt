package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [JobEntity::class], version = 2, exportSchema = false)
abstract class GeoSleuthDatabase : RoomDatabase() {
  abstract fun jobDao(): JobDao

  companion object {
    @Volatile
    private var INSTANCE: GeoSleuthDatabase? = null

    fun getDatabase(context: Context): GeoSleuthDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          GeoSleuthDatabase::class.java,
          "geosleuth_database"
        ).fallbackToDestructiveMigration().build()
        INSTANCE = instance
        instance
      }
    }
  }
}
