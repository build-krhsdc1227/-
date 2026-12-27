package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.data.model.ProjectStatus
import com.example.data.model.SupportedLanguages

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val videoUri: String,
    val durationMs: Long,
    val sourceLanguage: String = SupportedLanguages.AUTO_CODE,
    val detectedLanguage: String = "",
    val targetLanguage: String = "ja",
    val thumbnailPath: String = "",
    val fileSizeBytes: Long = 0L,
    val status: String = ProjectStatus.READY,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "subtitle_segments",
    foreignKeys = [
        ForeignKey(
            entity = VideoProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class SubtitleSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val segmentIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val translatedText: String = ""
)

data class ProjectSummary(
    val id: Long,
    val title: String,
    val videoUri: String,
    val durationMs: Long,
    val sourceLanguage: String,
    val detectedLanguage: String,
    val targetLanguage: String,
    val thumbnailPath: String,
    val fileSizeBytes: Long,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val segmentCount: Int,
    val translatedCount: Int
)

data class ProjectWithSegments(
    @Embedded val project: VideoProjectEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "projectId"
    )
    val segments: List<SubtitleSegmentEntity>
)
