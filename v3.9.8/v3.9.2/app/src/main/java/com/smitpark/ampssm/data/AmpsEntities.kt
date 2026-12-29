package com.smitpark.ampssm.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cached_members", indices = [Index(value = ["memCode"], unique = true)])
data class CachedMemberEntity(
    @PrimaryKey val id: Int,
    val memCode: String,
    val rfidTag: String = "",
    val regDate: String = "",
    val name: String,
    val fatherName: String = "",
    val gender: String = "Male",
    val address: String = "",
    val mobileNo: String = "",
    val photo: String = "",
    val aadharNo: String = "",
    val panCardNo: String = "",
    val rationCardNo: String = "",
    val bankName: String = "",
    val branchName: String = "",
    val accNo: String = "",
    val ifsc: String = "",
    val animalType: String = "Cow",
    val incentivePerLtr: Double = 0.0,
    val wantBill: Int = 1,
    val billMode: String = "BILL & SMS",
    val creditLimit: Double = 0.0,
    val shareCapital: Double = 0.0,
    val openingBalance: Double = 0.0,
    val status: String = "Active",
    val religion: String = "",
    val religionOther: String = "",
    val community: String = "",
    val communityOther: String = "",
    val caste: String = "",
    val customFieldsJson: String = "{}",
    val partyType: String = "Producer"
)

@Entity(tableName = "cached_rate_matrix", indices = [Index(value = ["animalType", "fat", "snf"], unique = true)])
data class CachedRateMatrixEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animalType: String,
    val fat: Double,
    val snf: Double,
    val ratePerLtr: Double,
    val tsFactor: Double? = null
)

@Entity(tableName = "cached_ts_slabs", indices = [Index(value = ["animalType", "fromTs", "toTs"])])
data class CachedTsSlabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animalType: String,
    val fromTs: Double,
    val toTs: Double,
    val tsRate: Double
)

@Entity(
    tableName = "procurement_queue",
    indices = [
        Index(value = ["clientUuid"], unique = true),
        Index(value = ["procDate", "shift"])
    ]
)
data class ProcurementQueueEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val clientUuid: String,
    val procDate: String,
    val procTime: String,
    val shift: String,
    val canNo: String,
    val memCode: String,
    val memberName: String,
    val mobileNo: String = "",
    val animalType: String = "Cow",
    val qtyLtr: Double,
    val fat: Double,
    val snf: Double,
    val lrVal: Double = 0.0,
    val waterPct: Double = 0.0,
    val ratePerLtr: Double,
    val incentivePerLtr: Double = 0.0,
    val grossAmount: Double,
    val wStatus: String = "Manual",
    val aStatus: String = "Manual",
    val scaleRaw: String = "",
    val analyserRaw: String = "",
    val sendSms: Int = 1,
    val allowDuplicate: Int = 0,
    val syncStatus: String = "PENDING", // PENDING | SYNCED | FAILED
    val serverId: Long = 0,
    val serverBillNo: String = "",
    val lastError: String = "",
    val attempts: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
