package app.unbuilt.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.unbuilt.UnbuiltApp
import app.unbuilt.data.ProjectRepository
import app.unbuilt.data.settings.SettingsRepository
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/**
 * Keeps [status] in step with the configuration and session, schedules
 * background syncs after local edits and runs passes one at a time.
 */
class SyncController(
    private val context: Context,
    val cloud: Cloud,
    private val settings: SettingsRepository,
    private val projects: ProjectRepository,
    private val status: MutableStateFlow<SyncStatus>,
    private val scope: CoroutineScope,
) {
    private val engine = SyncEngine(cloud, projects, settings)
    private val mutex = Mutex()

    sealed interface Outcome {
        data class Done(val report: SyncEngine.Report) : Outcome
        data class Skipped(val status: SyncStatus) : Outcome
        data class Failed(val message: String) : Outcome
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        scope.launch {
            settings.settings.map { CloudConfig.from(it) }.distinctUntilChanged().collectLatest { cfg ->
                val client = cloud.configure(cfg)
                if (client == null) { status.value = SyncStatus.NotConfigured; return@collectLatest }
                cloud.sessionStatus().collect { s ->
                    when (s) {
                        is SessionStatus.Authenticated -> {
                            if (status.value !is SyncStatus.Running) status.value = SyncStatus.Idle(lastSyncMs())
                            schedulePeriodic()
                            if (s.isNew) requestSync(delaySec = 0)
                        }
                        is SessionStatus.NotAuthenticated -> { status.value = SyncStatus.SignedOut; cancelPeriodic() }
                        is SessionStatus.RefreshFailure -> status.value = SyncStatus.Failed("Couldn't refresh your session. Check your connection.")
                        SessionStatus.Initializing -> Unit
                    }
                }
            }
        }
        projects.onLocalChange = { requestSync() }
    }

    /** Runs one pass now, in this process. Concurrent callers wait their turn. */
    suspend fun runOnce(): Outcome = mutex.withLock {
        status.value = SyncStatus.Running
        try {
            val r = engine.run()
            status.value = SyncStatus.Idle(lastSyncMs() ?: System.currentTimeMillis())
            Outcome.Done(r)
        } catch (e: SyncEngine.NotReady) {
            status.value = e.status
            Outcome.Skipped(e.status)
        } catch (e: kotlinx.coroutines.CancellationException) {
            status.value = SyncStatus.Idle(lastSyncMs())
            throw e
        } catch (e: Exception) {
            val msg = e.message?.lineSequence()?.firstOrNull()?.take(160) ?: "Sync failed"
            status.value = SyncStatus.Failed(msg)
            Outcome.Failed(msg)
        }
    }

    /** Schedules a background pass shortly after a change, if auto-sync is on and someone is signed in. */
    fun requestSync(delaySec: Long = 8) {
        scope.launch {
            val s = settings.current()
            if (!s.autoSync || cloud.userId() == null) return@launch
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints(s.syncOnWifiOnly))
                .setInitialDelay(delaySec, TimeUnit.SECONDS)
                .build()
            // REPLACE debounces bursts of edits into one pass.
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_ONCE, ExistingWorkPolicy.REPLACE, req)
        }
    }

    private suspend fun schedulePeriodic() {
        val s = settings.current()
        val wm = WorkManager.getInstance(context)
        if (!s.autoSync) { wm.cancelUniqueWork(WORK_PERIODIC); return }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(constraints(s.syncOnWifiOnly)).build()
        wm.enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    private fun cancelPeriodic() { WorkManager.getInstance(context).cancelUniqueWork(WORK_PERIODIC) }

    private fun constraints(wifiOnly: Boolean) = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    private suspend fun lastSyncMs(): Long? = settings.lastSync()?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

    companion object {
        const val WORK_ONCE = "unbuilt-sync"
        const val WORK_PERIODIC = "unbuilt-sync-periodic"
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sync = (applicationContext as UnbuiltApp).container.sync
        return when (sync.runOnce()) {
            is SyncController.Outcome.Done, is SyncController.Outcome.Skipped -> Result.success()
            is SyncController.Outcome.Failed -> if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
