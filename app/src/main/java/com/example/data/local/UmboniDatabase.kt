package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.security.MessageDigest

@Database(
    entities = [
        AdvanceEntity::class,
        DailyActivityEntity::class,
        OfflineSyncQueueEntity::class,
        PairEntity::class,
        ChatMessageEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class UmboniDatabase : RoomDatabase() {
    abstract fun umboniDao(): UmboniDao

    companion object {
        private val instances = mutableMapOf<String, UmboniDatabase>()

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pair_connections ADD COLUMN initiatorUid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pair_connections ADD COLUMN receiverUid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pair_connections ADD COLUMN lastRoleTransferId TEXT")
                db.execSQL(
                    "UPDATE pair_connections SET " +
                        "initiatorUid = CASE WHEN partnerARole = 'INITIATOR' THEN partnerAUid ELSE partnerBUid END, " +
                        "receiverUid = CASE WHEN partnerARole = 'INITIATOR' THEN partnerBUid ELSE partnerAUid END " +
                        "WHERE initiatorUid = ''"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `chat_messages` (" +
                        "`messageId` TEXT NOT NULL, " +
                        "`pairId` TEXT NOT NULL, " +
                        "`senderUid` TEXT NOT NULL, " +
                        "`senderName` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`linkedRecordId` TEXT, " +
                        "`linkedRecordLabel` TEXT, " +
                        "`sentAtMillis` INTEGER NOT NULL, " +
                        "`deliveryStatus` TEXT NOT NULL, " +
                        "`syncStatus` TEXT NOT NULL, " +
                        "`isFromMe` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`messageId`))"
                )
            }
        }

        fun getInstance(context: Context, userScopeId: String): UmboniDatabase {
            val safeKey = sha256Short(userScopeId)
            return synchronized(this) {
                instances.getOrPut(safeKey) {
                    Room.databaseBuilder(
                        context.applicationContext,
                        UmboniDatabase::class.java,
                        "umboni_$safeKey.db"
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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
