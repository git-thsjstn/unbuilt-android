package app.unbuilt.sync

import app.unbuilt.data.ProjectRepository
import app.unbuilt.data.db.ProjectEntity
import app.unbuilt.data.settings.SettingsRepository
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One sync pass: pull rows the server changed since the last pass, resolve
 * conflicts with [SyncPlanner], apply remote wins locally, then push local
 * edits and their photos/art.
 */
class SyncEngine(
    private val cloud: Cloud,
    private val projects: ProjectRepository,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Report(val pulled: Int, val pushed: Int)

    suspend fun run(): Report = withContext(Dispatchers.IO) {
        val cfg = CloudConfig.from(settings.current()) ?: throw NotReady(SyncStatus.NotConfigured)
        val client = cloud.configure(cfg) ?: throw NotReady(SyncStatus.NotConfigured)
        client.auth.awaitInitialization()
        val uid = cloud.userId() ?: throw NotReady(SyncStatus.SignedOut)
        val table = client.postgrest.from(Cloud.TABLE)
        val bucket = client.storage.from(Cloud.BUCKET)

        // 1. Pull everything the server touched since the last pass, a page at a time.
        val since = settings.lastSync()
        val remote = mutableListOf<RemoteProject>()
        var from = 0L
        while (true) {
            val page = table.select {
                filter { if (since != null) gt("modified_at", since) }
                order("modified_at", Order.ASCENDING)
                range(from, from + PAGE - 1)
            }.decodeList<RemoteProject>()
            remote += page
            if (page.size < PAGE) break
            from += PAGE
        }

        // 2. Plan.
        val dirty = projects.dirtyEntities()
        val local = (remote.map { it.id } + dirty.map { it.id }).distinct()
            .mapNotNull { projects.raw(it) }.associateBy { it.id }
        val plan = SyncPlanner.plan(dirty, local, remote)

        // 3. Apply remote wins, fetching any photo/art we don't have yet.
        val now = clock()
        for (r in plan.apply) {
            var e = SyncPlanner.toLocal(r, local[r.id], now)
            if (!e.deleted) {
                if (r.photoPath != null && e.photoFile == null) {
                    runCatching { bucket.downloadAuthenticated(r.photoPath) }.getOrNull()?.let {
                        projects.writeAsset(e.id, "photo.jpg", it); e = e.copy(photoFile = "photo.jpg")
                    }
                }
                if (r.artPath != null && e.artFile == null) {
                    runCatching { bucket.downloadAuthenticated(r.artPath) }.getOrNull()?.let {
                        projects.writeAsset(e.id, "art.png", it); e = e.copy(artFile = "art.png")
                    }
                }
            }
            projects.applyRemote(e)
        }

        // 4. Push local edits. Asset paths carry the edit time so other devices notice new files.
        var pushed = 0
        for (e in plan.push) {
            val photo = if (e.deleted) e.photoRemote else uploadIfNeeded(e, e.photoFile, e.photoRemote, "photo-${e.updatedAt}.jpg", "image/jpeg", uid, bucket)
            val art = if (e.deleted) e.artRemote else uploadIfNeeded(e, e.artFile, e.artRemote, "art-${e.updatedAt}.png", "image/png", uid, bucket)
            table.upsert(SyncPlanner.toRemote(e, uid, photo, art)) { onConflict = "id" }
            if (projects.markSynced(e, clock(), photo, art)) pushed++
            if (e.deleted) runCatching { bucket.delete(listOfNotNull(e.photoRemote, e.artRemote)) }
        }

        projects.purgeDeleted()
        remote.mapNotNull { it.modifiedAt }.maxOrNull()?.let { settings.setLastSync(it) }
        Report(plan.apply.size, pushed)
    }

    private suspend fun uploadIfNeeded(
        e: ProjectEntity, file: String?, remote: String?, name: String, mime: String, uid: String,
        bucket: io.github.jan.supabase.storage.BucketApi,
    ): String? {
        if (file == null) return null
        if (remote != null) return remote
        val f = projects.file(e.id, file) ?: return null
        val path = SyncPlanner.assetPath(uid, e.id, name)
        bucket.upload(path, f.readBytes()) { upsert = true; contentType = ContentType.parse(mime) }
        return path
    }

    /** Thrown when sync can't run yet; carries the status to show. */
    class NotReady(val status: SyncStatus) : Exception()

    companion object { const val PAGE = 500L }
}
