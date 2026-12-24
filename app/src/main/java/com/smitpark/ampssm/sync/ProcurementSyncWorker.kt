package com.smitpark.ampssm.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smitpark.ampssm.data.AmpsDatabase
import com.smitpark.ampssm.data.AppNotifier
import com.smitpark.ampssm.data.MobileApiClient
import org.json.JSONArray
import java.util.concurrent.TimeUnit

class ProcurementSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_ONE_TIME = "amps_proc_sync_now"
        const val UNIQUE_PERIODIC = "amps_proc_sync_periodic"

        fun enqueueNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<ProcurementSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_ONE_TIME, ExistingWorkPolicy.REPLACE, req)
        }

        fun ensurePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<ProcurementSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }

    override suspend fun doWork(): Result {
        if (!hasValidatedInternet(applicationContext)) return Result.retry()
        val api = MobileApiClient(applicationContext)
        if (api.getToken().isBlank()) return Result.success()

        val db = AmpsDatabase.get(applicationContext)
        val dao = db.dao()
        val pending = dao.getPendingBatch(50)
        if (pending.isEmpty()) return Result.success()

        val syncRes = api.syncBatch(pending)
        if (syncRes.isFailure) {
            val msg = syncRes.exceptionOrNull()?.message ?: "Sync failed"
            if (msg == "TOKEN_EXPIRED") {
                AppNotifier.notifyEvent(applicationContext, "Sync Paused", "Session expired — sign in again to sync ${pending.size} entry(ies).", 91)
                return Result.failure()
            }
            return Result.retry()
        }

        val root = syncRes.getOrNull() ?: return Result.retry()
        val results: JSONArray = root.optJSONArray("results") ?: JSONArray()
        var okCount = 0
        var failCount = 0
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val uuid = row.optString("client_uuid", "")
            if (uuid.isBlank()) continue
            when (row.optString("status", "")) {
                "synced", "existing" -> {
                    dao.markSynced(
                        uuid = uuid,
                        serverId = row.optLong("id", 0L),
                        billNo = row.optString("bill_no", "")
                    )
                    okCount++
                }
                "skipped" -> {
                    dao.markSynced(
                        uuid = uuid,
                        serverId = row.optLong("existing_id", 0L),
                        billNo = row.optString("existing_bill_no", "DUP")
                    )
                    okCount++
                }
                else -> {
                    dao.markFailed(uuid, row.optString("error", "Server rejected"))
                    failCount++
                }
            }
        }
        if (okCount > 0 || failCount > 0) {
            val summary = buildString {
                if (okCount > 0) append("Synced $okCount entr${if (okCount == 1) "y" else "ies"}")
                if (okCount > 0 && failCount > 0) append(" • ")
                if (failCount > 0) append("$failCount failed (check Sync tab)")
            }
            AppNotifier.notifyEvent(applicationContext, "AMPS-SM Sync Update", summary, 92)
        }
        return if (dao.getPendingCountOnce() > 0 && failCount == 0) Result.retry() else Result.success()
    }

    private fun hasValidatedInternet(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
