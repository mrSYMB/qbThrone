package io.nekohasekai.sagernet.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkerParameters
import androidx.work.multiprocess.RemoteCoroutineWorker
import androidx.work.multiprocess.RemoteListenableWorker
import androidx.work.multiprocess.RemoteWorkManager
import androidx.work.multiprocess.RemoteWorkerService
import com.google.common.util.concurrent.ListenableFuture
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The Android-only periodic update check (updateCheckAuto): a notification when a newer release exists. */
object UpdateScheduler {

    private const val WORK_NAME = "UpdateCheck"
    private const val STATE_PREFS = "update_state"
    private const val KEY_LAST_CHECK = "last_check"
    private const val INTERVAL_HOURS = 6L
    private const val INTERVAL_MS = INTERVAL_HOURS * 60 * 60 * 1000L

    /** Last completed attempt, wall clock; a foreground start reuses it instead of asking GitHub again. */
    fun lastCheck(context: Context): Long =
        context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECK, 0L)

    private fun markChecked(context: Context) {
        context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    /** One check with the same notification rules as the worker; also used when the app comes to the foreground. */
    suspend fun checkNow(context: Context) {
        if (!BuildConfig.IN_APP_UPDATER || !DataStore.updateCheckAuto) return
        val result = withContext(Dispatchers.IO) { UpdateChecker.check(context) }
        markChecked(context)
        if (result is UpdateChecker.Result.Available) {
            val offer = result.offer
            if (offer.versionCode == 0L || offer.versionCode != DataStore.updateSkippedVersionCode) {
                UpdateNotifications.available(context, offer)
            }
        }
    }

    /** On app start: keep the periodic work, and check at most once per interval. */
    fun checkOnStart(context: Context) {
        runOnDefaultDispatcher {
            if (!BuildConfig.IN_APP_UPDATER || !DataStore.updateCheckAuto) return@runOnDefaultDispatcher
            if (System.currentTimeMillis() - lastCheck(context) < INTERVAL_MS) return@runOnDefaultDispatcher
            checkNow(context)
        }
    }

    /**
     * (Re)schedules or cancels the daily check; [keepExisting] (app start) leaves a scheduled check alone. [enabled]
     * overrides updateCheckAuto from a change listener, which runs before the new value is stored.
     */
    fun schedule(keepExisting: Boolean = false, enabled: Boolean? = null) {
        runOnDefaultDispatcher {
            val workManager = RemoteWorkManager.getInstance(app)
            try {
                if (!BuildConfig.IN_APP_UPDATER || !(enabled ?: DataStore.updateCheckAuto)) {
                    workManager.cancelUniqueWork(WORK_NAME).await()
                    return@runOnDefaultDispatcher
                }
                val request = PeriodicWorkRequest.Builder(CheckTask::class.java, INTERVAL_HOURS, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInputData(
                        // Runs in the :bg process like the other workers.
                        Data.Builder()
                            .putString(RemoteListenableWorker.ARGUMENT_PACKAGE_NAME, app.packageName)
                            .putString(RemoteListenableWorker.ARGUMENT_CLASS_NAME, RemoteWorkerService::class.java.name)
                            .build()
                    )
                    .build()
                val policy = if (keepExisting) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
                workManager.enqueueUniquePeriodicWork(WORK_NAME, policy, request).await()
            } catch (e: Throwable) {
                Logs.w("UpdateScheduler: scheduling failed", e)
            }
        }
    }

    private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { cont ->
        addListener({
            try {
                cont.resume(get())
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            }
        }, { it.run() })
    }

    class CheckTask(appContext: Context, params: WorkerParameters) : RemoteCoroutineWorker(appContext, params) {
        override suspend fun doRemoteWork(): Result {
            checkNow(applicationContext)
            return Result.success()
        }
    }
}
