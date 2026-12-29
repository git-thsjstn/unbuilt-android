package app.unbuilt.sync

import app.unbuilt.data.db.ProjectEntity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {
    private fun local(id: String, updated: Long, dirty: Boolean, photo: String? = null, photoRemote: String? = null) = ProjectEntity(
        id = id, title = "L$id", category = "TECH", specJson = """{"v":$updated}""", createdAt = 1, updatedAt = updated,
        dirty = dirty, photoFile = photo, photoRemote = photoRemote,
    )

    private fun remote(id: String, updated: Long, photoPath: String? = null, deleted: Boolean = false) = RemoteProject(
        id = id, title = "R$id", category = "TECH", spec = JsonObject(mapOf("v" to JsonPrimitive(updated))), origin = "SCAN",
        createdAt = 1, updatedAt = updated, photoPath = photoPath, deleted = deleted,
    )

    @Test fun `newer remote beats an unsynced local edit`() {
        val l = local("a", 100, dirty = true)
        val plan = SyncPlanner.plan(listOf(l), mapOf("a" to l), listOf(remote("a", 200)))
        assertEquals(listOf("a"), plan.apply.map { it.id })
        assertTrue(plan.push.isEmpty())
    }

    @Test fun `newer local edit is pushed and the stale remote ignored`() {
        val l = local("a", 300, dirty = true)
        val plan = SyncPlanner.plan(listOf(l), mapOf("a" to l), listOf(remote("a", 200)))
        assertTrue(plan.apply.isEmpty())
        assertEquals(listOf("a"), plan.push.map { it.id })
    }

    @Test fun `a tie keeps local and pushes it only if dirty`() {
        val clean = local("a", 200, dirty = false)
        assertTrue(SyncPlanner.plan(emptyList(), mapOf("a" to clean), listOf(remote("a", 200))).let { it.apply.isEmpty() && it.push.isEmpty() })
        val dirty = local("b", 200, dirty = true)
        assertEquals(listOf("b"), SyncPlanner.plan(listOf(dirty), mapOf("b" to dirty), listOf(remote("b", 200))).push.map { it.id })
    }

    @Test fun `remote-only rows are created and local-only edits pushed`() {
        val l = local("mine", 50, dirty = true)
        val plan = SyncPlanner.plan(listOf(l), mapOf("mine" to l), listOf(remote("theirs", 10)))
        assertEquals(listOf("theirs"), plan.apply.map { it.id })
        assertEquals(listOf("mine"), plan.push.map { it.id })
    }

    @Test fun `round trip keeps the spec and maps file state`() {
        val l = local("a", 100, dirty = true, photo = "photo.jpg", photoRemote = "u/a/photo-1.jpg")
        val r = SyncPlanner.toRemote(l, "u", "u/a/photo-1.jpg", null)
        assertEquals("u", r.userId)
        assertEquals("""{"v":100}""", r.spec.toString())
        val back = SyncPlanner.toLocal(r, l, now = 999)
        assertEquals(l.specJson, back.specJson)
        assertEquals("photo.jpg", back.photoFile)            // same remote path: keep the local file
        assertFalse(back.dirty); assertEquals(999L, back.syncedAt)
        val moved = SyncPlanner.toLocal(r.copy(photoPath = "u/a/photo-2.jpg"), l, now = 1)
        assertEquals(null, moved.photoFile)                  // new remote photo: download it
    }

    @Test fun `asset paths start with the user id for storage policies`() {
        assertEquals("uid/pid/art-5.png", SyncPlanner.assetPath("uid", "pid", "art-5.png"))
    }
}
