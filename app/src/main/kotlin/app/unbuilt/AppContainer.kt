package app.unbuilt

import android.content.Context
import app.unbuilt.data.ProjectRepository
import app.unbuilt.data.db.UnbuiltDatabase
import app.unbuilt.data.secure.KeyVault
import app.unbuilt.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import app.unbuilt.sync.Cloud
import app.unbuilt.sync.SyncController
import app.unbuilt.sync.SyncStatus

/** Hand-rolled dependency container: one per process, created by [UnbuiltApp]. */
class AppContainer(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(context)
    val vault = KeyVault(context)
    val db = UnbuiltDatabase.create(context)
    val projects = ProjectRepository(db.projects(), context.filesDir)

    /** Updated by the sync engine; read by the UI for the cloud badge. */
    val syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.NotConfigured)
    val cloud = Cloud()
    val sync = SyncController(context, cloud, settings, projects, syncStatus, scope)
}
