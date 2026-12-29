package app.unbuilt.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class Origin { SAMPLE, SCAN, REMIX, IMPORT }

@Entity(tableName = "projects", indices = [Index("updatedAt"), Index("parentId"), Index("dirty")])
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    /** The Teardown spec as JSON; every view and export is derived from it. */
    val specJson: String,
    val origin: String = Origin.SCAN.name,
    /** Remix source project, if this is a variant. */
    val parentId: String? = null,
    val remixTheme: String? = null,
    val styleId: String = "technical",
    val favorite: Boolean = false,
    /** Local files relative to filesDir/projects/{id}/ (null when absent). */
    val photoFile: String? = null,
    val artFile: String? = null,
    /** Paths in the Supabase Storage bucket, once uploaded. */
    val photoRemote: String? = null,
    val artRemote: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** True while a local change still has to be pushed to the cloud. */
    val dirty: Boolean = true,
    /** Server updated_at (epoch ms) of the last version we pushed or pulled. */
    val syncedAt: Long? = null,
)

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects WHERE deleted = 0 ORDER BY favorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observe(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE parentId = :id AND deleted = 0 ORDER BY updatedAt DESC")
    fun observeVariants(id: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE dirty = 1")
    suspend fun dirty(): List<ProjectEntity>

    @Query("SELECT COUNT(*) FROM projects WHERE dirty = 1")
    fun observeDirtyCount(): Flow<Int>

    @Upsert
    suspend fun upsert(entity: ProjectEntity)

    @Query("UPDATE projects SET dirty = 0, syncedAt = :syncedAt, photoRemote = :photoRemote, artRemote = :artRemote WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long, syncedAt: Long, photoRemote: String?, artRemote: String?): Int

    @Query("DELETE FROM projects WHERE deleted = 1 AND dirty = 0")
    suspend fun purgeDeleted()

    @Query("DELETE FROM projects")
    suspend fun clear()
}

@Database(entities = [ProjectEntity::class], version = 1, exportSchema = true)
abstract class UnbuiltDatabase : RoomDatabase() {
    abstract fun projects(): ProjectDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): UnbuiltDatabase =
            if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, UnbuiltDatabase::class.java).allowMainThreadQueries().build()
            } else {
                Room.databaseBuilder(context, UnbuiltDatabase::class.java, "unbuilt.db").build()
            }
    }
}
