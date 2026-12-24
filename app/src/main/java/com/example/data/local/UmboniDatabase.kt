package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.security.MessageDigest

@Database(
    entities = [
        AdvanceEntity::class,
        DailyActivityEntity::class,
        OfflineSyncQueueEntity::class,
        PairEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class UmboniDatabase : RoomDatabase() {
    abstract fun umboniDao(): UmboniDao

    companion object {
        private val instances = mutableMapOf<String, UmboniDatabase>()

        fun getInstance(context: Context, userScopeId: String): UmboniDatabase {
            val safeKey = sha256Short(userScopeId)
            return synchronized(this) {
                instances.getOrPut(safeKey) {
                    Room.databaseBuilder(
                        context.applicationContext,
                        UmboniDatabase::class.java,
                        "umboni_$safeKey.db"
                    )
                        .fallbackToDestructiveMigration(true)
                        .build()
                }
            }
        }

        private fun sha256Short(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            return digest.take(10).joinToString("") { "%02x".format(it) }
        }
    }
}
