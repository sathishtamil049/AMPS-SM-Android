package com.smitpark.ampssm

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smitpark.ampssm.data.AmpsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies that upgrading Room v1 -> v2 -> v3 preserves unsynced procurement_queue rows
 * and cached member data without destructive table drops.
 */
@RunWith(AndroidJUnit4::class)
class AmpsDatabaseMigrationTest {
    private val testDbName = "amps_migration_test.db"

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(testDbName)
    }

    @Test
    fun migrate1To3_preservesMembersAndPendingQueue() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(testDbName)
        val dbFile = ctx.getDatabasePath(testDbName)
        dbFile.parentFile?.mkdirs()

        // Seed v1 schema matching AMPS-SM v3.0
        val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        raw.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_members` (
                `id` INTEGER NOT NULL,
                `memCode` TEXT NOT NULL,
                `rfidTag` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `mobileNo` TEXT NOT NULL,
                `animalType` TEXT NOT NULL,
                `incentivePerLtr` REAL NOT NULL,
                `wantBill` INTEGER NOT NULL,
                `billMode` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cached_members_memCode` ON `cached_members` (`memCode`)")
        raw.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_rate_matrix` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `animalType` TEXT NOT NULL,
                `fat` REAL NOT NULL,
                `snf` REAL NOT NULL,
                `ratePerLtr` REAL NOT NULL,
                `tsFactor` REAL
            )
            """.trimIndent()
        )
        raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cached_rate_matrix_animalType_fat_snf` ON `cached_rate_matrix` (`animalType`, `fat`, `snf`)")
        raw.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_ts_slabs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `animalType` TEXT NOT NULL,
                `fromTs` REAL NOT NULL,
                `toTs` REAL NOT NULL,
                `tsRate` REAL NOT NULL
            )
            """.trimIndent()
        )
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_ts_slabs_animalType_fromTs_toTs` ON `cached_ts_slabs` (`animalType`, `fromTs`, `toTs`)")
        raw.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `procurement_queue` (
                `localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `clientUuid` TEXT NOT NULL,
                `procDate` TEXT NOT NULL,
                `procTime` TEXT NOT NULL,
                `shift` TEXT NOT NULL,
                `canNo` TEXT NOT NULL,
                `memCode` TEXT NOT NULL,
                `memberName` TEXT NOT NULL,
                `mobileNo` TEXT NOT NULL,
                `animalType` TEXT NOT NULL,
                `qtyLtr` REAL NOT NULL,
                `fat` REAL NOT NULL,
                `snf` REAL NOT NULL,
                `lrVal` REAL NOT NULL,
                `waterPct` REAL NOT NULL,
                `ratePerLtr` REAL NOT NULL,
                `incentivePerLtr` REAL NOT NULL,
                `grossAmount` REAL NOT NULL,
                `wStatus` TEXT NOT NULL,
                `aStatus` TEXT NOT NULL,
                `scaleRaw` TEXT NOT NULL,
                `analyserRaw` TEXT NOT NULL,
                `sendSms` INTEGER NOT NULL,
                `syncStatus` TEXT NOT NULL,
                `serverId` INTEGER NOT NULL,
                `serverBillNo` TEXT NOT NULL,
                `lastError` TEXT NOT NULL,
                `attempts` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_procurement_queue_clientUuid` ON `procurement_queue` (`clientUuid`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_procurement_queue_procDate_shift` ON `procurement_queue` (`procDate`, `shift`)")

        raw.execSQL(
            "INSERT INTO `cached_members` VALUES (1, '7', '', 'SATHISH VT', '916384579849', 'Cow', 0.0, 1, 'BILL & SMS', 'Active')"
        )
        raw.execSQL(
            """
            INSERT INTO `procurement_queue` VALUES (
                1, 'uuid-keep-001', '2026-12-24', '07:00 AM', 'AM', '1', '7', 'SATHISH VT',
                '916384579849', 'Cow', 5.5, 4.0, 8.0, 0.0, 0.0, 41.04, 0.0, 225.72,
                'Manual', 'Manual', '', '', 0, 'PENDING', 0, '', '', 0, 1735000000000
            )
            """.trimIndent()
        )
        raw.version = 1
        raw.close()

        // Open via Room v3 migrations (no destructive fallback!)
        val migrated = Room.databaseBuilder(ctx, AmpsDatabase::class.java, testDbName)
            .addMigrations(AmpsDatabase.MIGRATION_1_2, AmpsDatabase.MIGRATION_2_3, AmpsDatabase.MIGRATION_3_4, AmpsDatabase.MIGRATION_4_5)
            .build()
        try {
            val members = migrated.dao().getAllMembers()
            assertEquals(1, members.size)
            assertEquals("7", members[0].memCode)
            assertEquals("Male", members[0].gender)
            assertEquals(0.0, members[0].creditLimit, 0.001)

            val queue = migrated.dao().getPendingBatch(10)
            assertEquals(1, queue.size)
            assertEquals("uuid-keep-001", queue[0].clientUuid)
            assertEquals(5.5, queue[0].qtyLtr, 0.001)
            assertEquals(0, queue[0].allowDuplicate)
            assertTrue(queue[0].syncStatus == "PENDING")
        } finally {
            migrated.close()
        }
    }
}
