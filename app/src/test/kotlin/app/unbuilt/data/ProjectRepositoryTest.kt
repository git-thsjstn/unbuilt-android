package app.unbuilt.data

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import app.unbuilt.data.db.Origin
import app.unbuilt.data.db.UnbuiltDatabase
import app.unbuilt.model.Samples
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ProjectRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: UnbuiltDatabase
    private lateinit var repo: ProjectRepository
    private var now = 1_000L
    private var changes = 0

    @Before fun setUp() {
        db = UnbuiltDatabase.create(ApplicationProvider.getApplicationContext<Context>(), inMemory = true)
        repo = ProjectRepository(db.projects(), tmp.root, clock = { now })
        repo.onLocalChange = { changes++ }
    }

    @After fun tearDown() = db.close()

    @Test fun `new projects are dirty and announce the change`() = runTest {
        val id = repo.create(Samples.watch, Origin.SCAN)
        val e = repo.raw(id)!!
        assertTrue(e.dirty); assertEquals(Origin.SCAN.name, e.origin); assertEquals(1, changes)
        assertEquals(Samples.watch.subject.name, e.title)
    }

    @Test fun `samples ship clean and become imports when edited`() = runTest {
        repo.seedSamples()
        assertEquals(Samples.all.size, repo.projects.first().size)
        assertEquals(0, repo.dirtyEntities().size)
        val id = repo.projects.first().first().id
        now = 2_000
        repo.rename(id, "My watch")
        val e = repo.raw(id)!!
        assertTrue(e.dirty); assertEquals(Origin.IMPORT.name, e.origin); assertEquals(2_000L, e.updatedAt)
        assertEquals("My watch", e.title)
        assertEquals(1, repo.dirtyEntities().size)
    }

    @Test fun `markSynced only clears rows that were not edited meanwhile`() = runTest {
        val id = repo.create(Samples.honeybee, Origin.SCAN)
        val snapshot = repo.raw(id)!!
        now = 5_000
        repo.toggleFavorite(id)                         // edited during the "upload"
        assertFalse(repo.markSynced(snapshot, 6_000, null, null))
        assertTrue(repo.raw(id)!!.dirty)
        assertTrue(repo.markSynced(repo.raw(id)!!, 6_000, "u/p/photo.jpg", null))
        val e = repo.raw(id)!!
        assertFalse(e.dirty); assertEquals(6_000L, e.syncedAt); assertEquals("u/p/photo.jpg", e.photoRemote)
    }

    @Test fun `applying server state never marks rows dirty`() = runTest {
        val id = repo.create(Samples.scooter, Origin.SCAN)
        val before = changes
        repo.applyRemote(repo.raw(id)!!.copy(title = "From tablet", dirty = false, updatedAt = 9_000))
        assertEquals(before, changes)
        assertFalse(repo.raw(id)!!.dirty)
        assertEquals("From tablet", repo.get(id)!!.title)
    }

    @Test fun `deleted rows are purged only once synced`() = runTest {
        val id = repo.create(Samples.sunflower, Origin.SCAN)
        repo.delete(id)
        repo.purgeDeleted()
        assertTrue(repo.raw(id)!!.deleted)              // still waiting to tell the server
        repo.markSynced(repo.raw(id)!!, 7_000, null, null)
        repo.purgeDeleted()
        assertNull(repo.raw(id))
    }
}
