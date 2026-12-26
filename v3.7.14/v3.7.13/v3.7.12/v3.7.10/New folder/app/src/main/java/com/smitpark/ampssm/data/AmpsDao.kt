package com.smitpark.ampssm.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AmpsDao {

    @Query("SELECT * FROM cached_members ORDER BY id ASC")
    fun observeMembers(): Flow<List<CachedMemberEntity>>

    @Query("SELECT * FROM cached_members ORDER BY id ASC")
    suspend fun getAllMembers(): List<CachedMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(items: List<CachedMemberEntity>)

    @Query("DELETE FROM cached_members")
    suspend fun clearMembers()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRateMatrix(items: List<CachedRateMatrixEntity>)

    @Query("DELETE FROM cached_rate_matrix")
    suspend fun clearRateMatrix()

    @Query(
        "SELECT * FROM cached_rate_matrix WHERE LOWER(animalType)=LOWER(:animal) " +
            "AND ABS(fat - :fat) < 0.05 AND ABS(snf - :snf) < 0.05 LIMIT 1"
    )
    suspend fun findMatrixRate(animal: String, fat: Double, snf: Double): CachedRateMatrixEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTsSlabs(items: List<CachedTsSlabEntity>)

    @Query("DELETE FROM cached_ts_slabs")
    suspend fun clearTsSlabs()

    @Query(
        "SELECT * FROM cached_ts_slabs WHERE LOWER(animalType)=LOWER(:animal) " +
            "AND :ts >= fromTs AND :ts <= toTs ORDER BY id DESC LIMIT 1"
    )
    suspend fun findTsSlab(animal: String, ts: Double): CachedTsSlabEntity?

    @Query(
        "SELECT * FROM cached_rate_matrix WHERE ABS(fat - :fat) < 0.05 " +
            "AND ABS(snf - :snf) < 0.05 ORDER BY id DESC LIMIT 1"
    )
    suspend fun findMatrixRateAnyAnimal(fat: Double, snf: Double): CachedRateMatrixEntity?

    @Query(
        "SELECT * FROM cached_ts_slabs WHERE :ts >= fromTs AND :ts <= toTs " +
            "ORDER BY id DESC LIMIT 1"
    )
    suspend fun findTsSlabAnyAnimal(ts: Double): CachedTsSlabEntity?

    @Query("DELETE FROM procurement_queue WHERE (:serverId > 0 AND serverId = :serverId) OR (:billNo != '' AND serverBillNo = :billNo)")
    suspend fun deleteByServerRef(serverId: Long, billNo: String)

    @Query("SELECT * FROM procurement_queue WHERE procDate = :date AND (:shift = '' OR shift = :shift) ORDER BY localId DESC")
    fun observeShiftQueue(date: String, shift: String): Flow<List<ProcurementQueueEntity>>

    @Query("SELECT * FROM procurement_queue ORDER BY localId DESC LIMIT 300")
    fun observeAllQueue(): Flow<List<ProcurementQueueEntity>>

    @Query("SELECT COUNT(*) FROM procurement_queue WHERE syncStatus IN ('PENDING','FAILED')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM procurement_queue WHERE syncStatus = 'FAILED'")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM procurement_queue WHERE syncStatus = 'SYNCED'")
    fun observeSyncedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM procurement_queue WHERE syncStatus IN ('PENDING','FAILED')")
    suspend fun getPendingCountOnce(): Int

    @Query("SELECT * FROM procurement_queue WHERE syncStatus IN ('PENDING','FAILED') ORDER BY localId ASC LIMIT :limit")
    suspend fun getPendingBatch(limit: Int = 50): List<ProcurementQueueEntity>

    @Query("SELECT * FROM procurement_queue ORDER BY localId DESC LIMIT :limit")
    suspend fun getAllQueue(limit: Int = 500): List<ProcurementQueueEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertQueueEntry(entry: ProcurementQueueEntity): Long

    @Query(
        "UPDATE procurement_queue SET syncStatus='SYNCED', serverId=:serverId, " +
            "serverBillNo=:billNo, lastError='' WHERE clientUuid=:uuid"
    )
    suspend fun markSynced(uuid: String, serverId: Long, billNo: String)

    @Query(
        "UPDATE procurement_queue SET syncStatus='FAILED', lastError=:err, attempts=attempts+1 " +
            "WHERE clientUuid=:uuid"
    )
    suspend fun markFailed(uuid: String, err: String)

    @Query("UPDATE procurement_queue SET syncStatus='PENDING', lastError='' WHERE clientUuid=:uuid")
    suspend fun resetEntryToPending(uuid: String)

    @Query("UPDATE procurement_queue SET syncStatus='PENDING', lastError='' WHERE syncStatus='FAILED'")
    suspend fun resetAllFailedToPending()

    @Query("DELETE FROM procurement_queue WHERE syncStatus='SYNCED'")
    suspend fun clearSyncedHistory()

    @Query("DELETE FROM procurement_queue")
    suspend fun clearAllQueue()

    @Query("DELETE FROM procurement_queue WHERE localId = :localId")
    suspend fun deleteQueueEntry(localId: Long)
}
