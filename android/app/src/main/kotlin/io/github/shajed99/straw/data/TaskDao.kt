package io.github.shajed99.straw.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import io.github.shajed99.straw.bridge.TaskStatus
import kotlinx.coroutines.flow.Flow

/** Queries on the task queue (SDD 7.3). */
@Dao
interface TaskDao {
    @Insert suspend fun insertAll(tasks: List<TaskEntity>): List<Long>

    @Update suspend fun update(task: TaskEntity)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT id FROM tasks WHERE normalisedUrl = :url AND status IN (:active) LIMIT 1")
    suspend fun findByUrl(url: String, active: List<TaskStatus>): Long?

    @Query("SELECT * FROM tasks WHERE status = 'QUEUED' ORDER BY createdAtMs, id LIMIT :limit")
    suspend fun nextQueued(limit: Int): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE status = :status")
    suspend fun byStatus(status: TaskStatus): List<TaskEntity>

    /** Everything Home shows: not cancelled, and not completed-and-imported. */
    @Query("SELECT * FROM tasks WHERE NOT (status = 'COMPLETED' AND importedToLibrary) AND status != 'CANCELLED' ORDER BY createdAtMs, id")
    suspend fun visible(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE status = 'COMPLETED' AND NOT importedToLibrary ORDER BY createdAtMs, id")
    suspend fun completedNotImported(): List<TaskEntity>

    @Query("DELETE FROM tasks WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM tasks WHERE status IN ('QUEUED','DOWNLOADING','PROCESSING','WAITING_FOR_NETWORK')")
    suspend fun workCount(): Int

    @Query("SELECT * FROM tasks")
    fun observeAll(): Flow<List<TaskEntity>>
}
