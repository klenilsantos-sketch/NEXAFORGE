package com.nexaforge.studio.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import com.nexaforge.studio.domain.model.ProjectRecord

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val originalImagePath: String?,
    val maskBundleJson: String?,
    val manualEditsJson: String?,
    val approvedSelectionVersion: Int,
    val isSelectionApproved: Boolean,
    val resultIdsJson: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    fun toDomain(): ProjectRecord = ProjectRecord(
        id = id,
        name = name,
        originalImagePath = originalImagePath,
        maskBundleJson = maskBundleJson,
        manualEditsJson = manualEditsJson,
        approvedSelectionVersion = approvedSelectionVersion,
        isSelectionApproved = isSelectionApproved,
        resultIdsJson = resultIdsJson,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    companion object {
        fun fromDomain(record: ProjectRecord): ProjectEntity = ProjectEntity(
            id = record.id,
            name = record.name,
            originalImagePath = record.originalImagePath,
            maskBundleJson = record.maskBundleJson,
            manualEditsJson = record.manualEditsJson,
            approvedSelectionVersion = record.approvedSelectionVersion,
            isSelectionApproved = record.isSelectionApproved,
            resultIdsJson = record.resultIdsJson,
            createdAtMillis = record.createdAtMillis,
            updatedAtMillis = record.updatedAtMillis
        )
    }
}

@Entity(
    tableName = "generation_history",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("projectId"), Index("createdAtMillis")]
)
data class HistoryEntity(
    @PrimaryKey val id: String,
    val projectId: String?,
    val promptPositive: String,
    val promptNegative: String,
    val weightsSummary: String,
    val modelId: String,
    val parametersJson: String,
    val seed: Long,
    val mode: String,
    val outputImageUri: String?,
    val createdAtMillis: Long
) {
    fun toDomain(): GenerationHistoryRecord = GenerationHistoryRecord(
        id = id,
        projectId = projectId,
        promptPositive = promptPositive,
        promptNegative = promptNegative,
        weightsSummary = weightsSummary,
        modelId = modelId,
        parametersJson = parametersJson,
        seed = seed,
        mode = mode,
        outputImageUri = outputImageUri,
        createdAtMillis = createdAtMillis
    )

    companion object {
        fun fromDomain(record: GenerationHistoryRecord): HistoryEntity = HistoryEntity(
            id = record.id,
            projectId = record.projectId,
            promptPositive = record.promptPositive,
            promptNegative = record.promptNegative,
            weightsSummary = record.weightsSummary,
            modelId = record.modelId,
            parametersJson = record.parametersJson,
            seed = record.seed,
            mode = record.mode,
            outputImageUri = record.outputImageUri,
            createdAtMillis = record.createdAtMillis
        )
    }
}
