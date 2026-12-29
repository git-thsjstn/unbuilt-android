package app.unbuilt.sync

import app.unbuilt.data.db.ProjectEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * One row of the `projects` table (see supabase/schema.sql). Timestamps are
 * client epoch milliseconds and decide conflicts; `modified_at` is set by the
 * server and only drives incremental pulls, so device clock skew can't hide rows.
 */
@Serializable
data class RemoteProject(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    val title: String,
    val category: String,
    /** The teardown JSON, stored as jsonb. */
    val spec: JsonElement,
    val origin: String,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("remix_theme") val remixTheme: String? = null,
    @SerialName("style_id") val styleId: String = "technical",
    val favorite: Boolean = false,
    @SerialName("photo_path") val photoPath: String? = null,
    @SerialName("art_path") val artPath: String? = null,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    @SerialName("modified_at") val modifiedAt: String? = null,
)

object SyncPlanner {

    data class Plan(
        /** Local rows to upload. */
        val push: List<ProjectEntity>,
        /** Remote rows that replace (or create) local rows. */
        val apply: List<RemoteProject>,
    )

    /**
     * Last-write-wins by `updatedAt`. A remote row wins when it is strictly newer
     * than the local copy or the row only exists remotely. Otherwise the local
     * copy stays, and is pushed if it has unsynced edits.
     */
    fun plan(dirty: List<ProjectEntity>, local: Map<String, ProjectEntity>, remote: List<RemoteProject>): Plan {
        val apply = mutableListOf<RemoteProject>()
        val overwritten = HashSet<String>()
        for (r in remote) {
            val l = local[r.id]
            val remoteWins = when {
                l == null -> true
                r.updatedAt > l.updatedAt -> true
                else -> false
            }
            if (remoteWins) { apply += r; overwritten += r.id }
        }
        val push = dirty.filter { it.id !in overwritten }
        return Plan(push, apply)
    }

    fun toRemote(e: ProjectEntity, userId: String, photoPath: String?, artPath: String?) = RemoteProject(
        id = e.id, userId = userId, title = e.title, category = e.category, spec = Json.parseToJsonElement(e.specJson), origin = e.origin,
        parentId = e.parentId, remixTheme = e.remixTheme, styleId = e.styleId, favorite = e.favorite,
        photoPath = photoPath, artPath = artPath, createdAt = e.createdAt, updatedAt = e.updatedAt, deleted = e.deleted,
    )

    /** Merges a remote row into a local entity, keeping local file names that still apply. */
    fun toLocal(r: RemoteProject, existing: ProjectEntity?, now: Long) = ProjectEntity(
        id = r.id, title = r.title, category = r.category, specJson = r.spec.toString(), origin = r.origin,
        parentId = r.parentId, remixTheme = r.remixTheme, styleId = r.styleId, favorite = r.favorite,
        photoFile = existing?.photoFile?.takeIf { r.photoPath != null && existing.photoRemote == r.photoPath },
        artFile = existing?.artFile?.takeIf { r.artPath != null && existing.artRemote == r.artPath },
        photoRemote = r.photoPath, artRemote = r.artPath,
        createdAt = r.createdAt, updatedAt = r.updatedAt, deleted = r.deleted,
        dirty = false, syncedAt = now,
    )

    /** Storage paths start with the user id so bucket policies can scope them. */
    fun assetPath(userId: String, projectId: String, name: String) = "$userId/$projectId/$name"
}
