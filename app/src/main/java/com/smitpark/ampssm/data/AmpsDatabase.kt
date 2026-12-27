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
    version = 5,
    exportSchema = true
)
abstract class AmpsDatabase : RoomDatabase() {
    abstract fun dao(): AmpsDao

    companion object {
        @Volatile
        private var INSTANCE: AmpsDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_members ADD COLUMN regDate TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN fatherName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN gender TEXT NOT NULL DEFAULT 'Male'")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN address TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN photo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN aadharNo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN panCardNo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN rationCardNo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN bankName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN branchName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN accNo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN ifsc TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN creditLimit REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN shareCapital REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN openingBalance REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE procurement_queue ADD COLUMN allowDuplicate INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_members ADD COLUMN religion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN religionOther TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN community TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN communityOther TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN caste TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_members ADD COLUMN customFieldsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_members ADD COLUMN partyType TEXT NOT NULL DEFAULT 'Producer'")
            }
        }

        fun get(context: Context): AmpsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AmpsDatabase::class.java,
                    "amps_sm_native.db"
                )
                    // Never allow destructive fallback — preserve unsynced farmer milk entries.
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
