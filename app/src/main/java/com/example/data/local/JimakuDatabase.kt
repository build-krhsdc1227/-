package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [VideoProjectEntity::class, SubtitleSegmentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class JimakuDatabase : RoomDatabase() {
    abstract fun jimakuDao(): JimakuDao

    companion object {
        @Volatile
        private var INSTANCE: JimakuDatabase? = null

        fun getInstance(context: Context): JimakuDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JimakuDatabase::class.java,
                    "jimaku_lab.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
