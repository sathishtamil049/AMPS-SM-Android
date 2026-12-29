package com.smitpark.ampssm.sync

import com.smitpark.ampssm.BuildConfig
import com.smitpark.ampssm.data.AppUpdateManager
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
        private const val MAX_RETRY_ATTEMPTS = 5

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
        val api = MobileApiClient(applicationContext)
        val (connected, validated) = inspectNetwork(applicationContext)
        if (!connected) {
            api.setLastSyncDiagnostic("No active internet interface — waiting to retry")
            return if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
        }
        // Background poll for available app updates & server notifications
        checkBackgroundNotificationsAndUpdates(api)

        if (api.getToken().isBlank()) return Result.success()

        val db = AmpsDatabase.get(applicationContext)
        val dao = db.dao()
        val pending = dao.getPendingBatch(50)
        if (pending.isEmpty()) return Result.success()

        val netTag = if (validated) "validated=true" else "validated=false"
        val syncRes = api.syncBatch(pending)
        if (syncRes.isFailure) {
            val msg = syncRes.exceptionOrNull()?.message ?: "Sync failed"
            if (msg == "TOKEN_EXPIRED") {
                api.setLastSyncDiagnostic("Paused: session expired ($netTag)")
                AppNotifier.notifyEvent(applicationContext, "Sync Paused", "Session expired — sign in again to sync ${pending.size} entry(ies).", 91)
                return Result.failure()
            }
            val attempt = runAttemptCount + 1
            api.setLastSyncDiagnostic("Retry $attempt/$MAX_RETRY_ATTEMPTS failed ($netTag): $msg")
            if (attempt >= MAX_RETRY_ATTEMPTS) {
                AppNotifier.notifyEvent(
                    applicationContext,
                    "Sync Paused After Retries",
                    "Pending ${pending.size} entry(ies): $msg. Check Sync tab.",
                    93
                )
                return Result.failure()
            }
            return Result.retry()
        }

        val root = syncRes.getOrNull() ?: run {
            api.setLastSyncDiagnostic("Empty sync response ($netTag)")
            return if (runAttemptCount + 1 >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
        }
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
        api.setLastSyncDiagnostic("Synced=$okCount, Failed=$failCount ($netTag)")
        if (okCount > 0 || failCount > 0) {
            val summary = buildString {
                if (okCount > 0) append("Synced $okCount entr${if (okCount == 1) "y" else "ies"}")
                if (okCount > 0 && failCount > 0) append(" • ")
                if (failCount > 0) append("$failCount failed (check Sync tab)")
            }
            AppNotifier.notifyEvent(applicationContext, "AMPS-SM Sync Update", summary, 92)
        }
        return if (dao.getPendingCountOnce() > 0 && failCount == 0 && runAttemptCount + 1 < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    private suspend fun checkBackgroundNotificationsAndUpdates(api: MobileApiClient) {
        try {
            api.checkAppUpdate().onSuccess { j ->
                val m = AppUpdateManager.parseManifest(j)
                if (m != null && AppUpdateManager.isUpdateAvailable(m, BuildConfig.VERSION_CODE)) {
                    val mand = AppUpdateManager.isMandatory(m, BuildConfig.VERSION_CODE)
                    if (mand || api.getNotifiedOptionalUpdateCode() < m.versionCode) {
                        AppNotifier.notifyLiveAlert(
                            applicationContext,
                            if (mand) "Required Update: AMPS-SM v${m.versionName}" else "Update Available: AMPS-SM v${m.versionName}",
                            if (mand) "Mandatory update required. Tap to install v${m.versionName}." else "Tap to download & install v${m.versionName}.",
                            idOffset = 880,
                            openAction = "open_update"
                        )
                        api.setNotifiedOptionalUpdateCode(m.versionCode)
                    }
                }
            }
        } catch (_: Exception) {}

        if (api.getToken().isBlank()) return
        try {
            api.fetchNotifications().onSuccess { list ->
                val newlyArrived = list.filter { !api.hasNotifiedId(it.optString("id", "")) }
                if (newlyArrived.isNotEmpty()) {
                    newlyArrived.take(3).forEachIndexed { idx, item ->
                        AppNotifier.notifyLiveAlert(
                            applicationContext,
                            item.optString("title", "AMPS-SM Alert"),
                            item.optString("message", ""),
                            idOffset = 750 + idx,
                            openAction = "open_alerts"
                        )
                    }
                    api.markIdsNotified(newlyArrived.map { it.optString("id", "") })
                }
            }
        } catch (_: Exception) {}
    }

    private fun inspectNetwork(ctx: Context): Pair<Boolean, Boolean> {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return (false to false)
        val net = cm.activeNetwork ?: return (false to false)
        val caps = cm.getNetworkCapabilities(net) ?: return (false to false)
        val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValid = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return (hasNet to isValid)
    }
}
