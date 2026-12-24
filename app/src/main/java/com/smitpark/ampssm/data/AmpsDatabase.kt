package com.smitpark.ampssm.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedMemberEntity::class,
        CachedRateMatrixEntity::class,
        CachedTsSlabEntity::class,
        ProcurementQueueEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AmpsDatabase : RoomDatabase() {
    abstract fun dao(): AmpsDao

    companion object {
        @Volatile
        private var INSTANCE: AmpsDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE procurement_queue ADD COLUMN allowDuplicate INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun get(context: Context): AmpsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AmpsDatabase::class.java,
                    "amps_sm_native.db"
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
