package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalP2pMessageEntity::class,
        QueuedCloudMessageEntity::class,
        CachedBulletinEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class WyoLocalDatabase : RoomDatabase() {
    abstract fun localDao(): LocalDao

    companion object {
        @Volatile
        private var INSTANCE: WyoLocalDatabase? = null

        fun getInstance(context: Context): WyoLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WyoLocalDatabase::class.java,
                    "wyo_connect_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
