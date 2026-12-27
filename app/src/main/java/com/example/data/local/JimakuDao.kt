package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JimakuDao {

    @Query(
        """
        SELECT p.*,
            (SELECT COUNT(*) FROM subtitle_segments s WHERE s.projectId = p.id) AS segmentCount,
            (SELECT COUNT(*) FROM subtitle_segments s WHERE s.projectId = p.id AND TRIM(s.translatedText) != '') AS translatedCount
        FROM video_projects p
        ORDER BY p.updatedAt DESC
        """
    )
    fun observeProjectSummaries(): Flow<List<ProjectSummary>>

    @Transaction
    @Query("SELECT * FROM video_projects WHERE id = :projectId")
    fun observeProjectWithSegments(projectId: Long): Flow<ProjectWithSegments?>

    @Query("SELECT * FROM video_projects WHERE id = :projectId")
    suspend fun getProjectById(projectId: Long): VideoProjectEntity?

    @Query("SELECT * FROM subtitle_segments WHERE projectId = :projectId ORDER BY startMs ASC, segmentIndex ASC")
    suspend fun getSegmentsForProject(projectId: Long): List<SubtitleSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: VideoProjectEntity): Long

    @Update
    suspend fun updateProject(project: VideoProjectEntity)

    @Query("DELETE FROM video_projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<SubtitleSegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: SubtitleSegmentEntity): Long

    @Update
    suspend fun updateSegment(segment: SubtitleSegmentEntity)

    @Query("DELETE FROM subtitle_segments WHERE id = :segmentId")
    suspend fun deleteSegmentById(segmentId: Long)

    @Query("DELETE FROM subtitle_segments WHERE projectId = :projectId")
    suspend fun deleteSegmentsForProject(projectId: Long)

    @Transaction
    suspend fun replaceSegmentsForProject(
        projectId: Long,
        segments: List<SubtitleSegmentEntity>,
        detectedLanguage: String,
        status: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        deleteSegmentsForProject(projectId)
        insertSegments(segments)
        val existing = getProjectById(projectId) ?: return
        updateProject(
            existing.copy(
                detectedLanguage = detectedLanguage,
                status = status,
                updatedAt = updatedAt
            )
        )
    }

    @Transaction
    suspend fun saveTranslations(
        projectId: Long,
        updatedSegments: List<SubtitleSegmentEntity>,
        targetLanguage: String,
        status: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        updatedSegments.forEach { updateSegment(it) }
        val existing = getProjectById(projectId) ?: return
        updateProject(
            existing.copy(
                targetLanguage = targetLanguage,
                status = status,
                updatedAt = updatedAt
            )
        )
    }
}
