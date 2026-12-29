package app.unbuilt.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.unbuilt.data.db.Origin
import app.unbuilt.data.db.ProjectDao
import app.unbuilt.data.db.ProjectEntity
import app.unbuilt.model.Category
import app.unbuilt.model.Samples
import app.unbuilt.model.Teardown
import app.unbuilt.model.TeardownJson
import app.unbuilt.model.TeardownValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A project with its spec decoded. */
data class Project(val entity: ProjectEntity, val teardown: Teardown) {
    val id get() = entity.id
    val title get() = entity.title
    val category: Category get() = teardown.subject.category
    val isVariant get() = entity.parentId != null
    val origin: Origin get() = Origin.entries.firstOrNull { it.name == entity.origin } ?: Origin.SCAN
}

class ProjectRepository(
    private val dao: ProjectDao,
    private val filesDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Called after every local change so sync can be scheduled. */
    var onLocalChange: () -> Unit = {},
) {
    private val decoded = ConcurrentHashMap<String, Pair<Long, Teardown>>()

    private fun decode(e: ProjectEntity): Teardown {
        decoded[e.id]?.let { (stamp, t) -> if (stamp == e.updatedAt) return t }
        val t = runCatching { TeardownJson.decode(e.specJson) }.getOrElse { Samples.watch.copy(notes = listOf("Spec could not be read: ${it.message}")) }
        decoded[e.id] = e.updatedAt to t
        return t
    }

    val projects: Flow<List<Project>> = dao.observeAll().map { list -> list.map { Project(it, decode(it)) } }

    fun project(id: String): Flow<Project?> = dao.observe(id).map { e -> e?.takeIf { !it.deleted }?.let { Project(it, decode(it)) } }

    fun variants(id: String): Flow<List<Project>> = dao.observeVariants(id).map { l -> l.map { Project(it, decode(it)) } }

    val pendingSyncCount: Flow<Int> = dao.observeDirtyCount()

    suspend fun get(id: String): Project? = dao.get(id)?.let { Project(it, decode(it)) }

    fun dir(id: String) = File(filesDir, "projects/$id").apply { mkdirs() }
    fun file(id: String, name: String?) = name?.let { File(dir(id), it) }?.takeIf { it.exists() }

    /** Adds the bundled sample projects (only once per install). */
    suspend fun seedSamples() {
        val now = clock()
        Samples.all.forEachIndexed { i, t ->
            val id = "sample-" + t.subject.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            if (dao.get(id) == null) {
                dao.upsert(
                    ProjectEntity(
                        id = id, title = t.subject.name, category = t.subject.category.name,
                        specJson = TeardownJson.encode(t), origin = Origin.SAMPLE.name,
                        createdAt = now - i, updatedAt = now - i,
                        // Samples ship with the app, so they are never uploaded.
                        dirty = false,
                    ),
                )
            }
        }
    }

    suspend fun create(
        teardown: Teardown,
        origin: Origin,
        photo: Bitmap? = null,
        parentId: String? = null,
        remixTheme: String? = null,
        styleId: String = "technical",
        art: ByteArray? = null,
    ): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val clean = TeardownValidator.clean(teardown).teardown
        val photoName = photo?.let { save(id, "photo.jpg", it) }
        val artName = art?.let { File(dir(id), "art.png").writeBytes(it); "art.png" }
        val now = clock()
        dao.upsert(
            ProjectEntity(
                id = id, title = clean.subject.name, category = clean.subject.category.name,
                specJson = TeardownJson.encode(clean), origin = origin.name, parentId = parentId,
                remixTheme = remixTheme, styleId = styleId, photoFile = photoName, artFile = artName,
                createdAt = now, updatedAt = now,
            ),
        )
        onLocalChange()
        id
    }

    /** Copies the parent's photo into a new variant so each project owns its files. */
    suspend fun inheritPhoto(fromId: String, toId: String) = withContext(Dispatchers.IO) {
        val src = get(fromId)?.entity?.photoFile?.let { file(fromId, it) } ?: return@withContext
        src.copyTo(File(dir(toId), "photo.jpg"), overwrite = true)
        edit(toId) { it.copy(photoFile = "photo.jpg") }
    }

    suspend fun updateSpec(id: String, teardown: Teardown) = edit(id) {
        val clean = TeardownValidator.clean(teardown).teardown
        it.copy(specJson = TeardownJson.encode(clean), title = it.title.ifBlank { clean.subject.name }, category = clean.subject.category.name)
    }

    suspend fun rename(id: String, title: String) = edit(id) { it.copy(title = title.trim().ifEmpty { it.title }) }
    suspend fun setStyle(id: String, styleId: String) = edit(id) { it.copy(styleId = styleId) }
    suspend fun toggleFavorite(id: String) = edit(id) { it.copy(favorite = !it.favorite) }
    suspend fun delete(id: String) = edit(id) { it.copy(deleted = true) }

    suspend fun setArt(id: String, png: ByteArray) = withContext(Dispatchers.IO) {
        File(dir(id), "art.png").writeBytes(png)
        edit(id) { it.copy(artFile = "art.png", artRemote = null) }
    }

    suspend fun duplicate(id: String): String? {
        val p = get(id) ?: return null
        val newId = create(p.teardown, Origin.IMPORT, styleId = p.entity.styleId)
        rename(newId, p.title + " copy")
        inheritPhoto(id, newId)
        return newId
    }

    private suspend fun edit(id: String, f: (ProjectEntity) -> ProjectEntity) {
        val e = dao.get(id) ?: return
        val next = f(e)
        // Samples become user projects (and start syncing) once edited.
        val origin = if (e.origin == Origin.SAMPLE.name && next != e) Origin.IMPORT.name else next.origin
        dao.upsert(next.copy(origin = origin, updatedAt = maxOf(clock(), e.updatedAt + 1), dirty = true))
        onLocalChange()
    }

    fun loadPhoto(p: Project, maxSide: Int = 2048): Bitmap? = file(p.id, p.entity.photoFile)?.let { decodeSampled(it, maxSide) }
    // Sync support. These bypass edit() so applying server state never marks rows dirty.
    suspend fun dirtyEntities(): List<ProjectEntity> = dao.dirty()
    suspend fun raw(id: String): ProjectEntity? = dao.get(id)
    suspend fun applyRemote(e: ProjectEntity) { dao.upsert(e); decoded.remove(e.id) }
    suspend fun markSynced(e: ProjectEntity, syncedAt: Long, photoRemote: String?, artRemote: String?): Boolean =
        dao.markSynced(e.id, e.updatedAt, syncedAt, photoRemote, artRemote) > 0
    suspend fun purgeDeleted() = dao.purgeDeleted()
    suspend fun writeAsset(id: String, name: String, bytes: ByteArray) = withContext(Dispatchers.IO) { File(dir(id), name).writeBytes(bytes) }

    fun loadArt(p: Project, maxSide: Int = 2048): Bitmap? = file(p.id, p.entity.artFile)?.let { decodeSampled(it, maxSide) }

    private fun save(id: String, name: String, bmp: Bitmap): String {
        File(dir(id), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return name
    }

    companion object {
        fun decodeSampled(f: File, maxSide: Int): Bitmap? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            if (o.outWidth <= 0) return null
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
            return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
