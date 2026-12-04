package com.nexaforge.studio.domain.model

data class ProjectRecord(
    val id: String,
    val name: String,
    val originalImagePath: String? = null,
    val maskBundleJson: String? = null,
    val manualEditsJson: String? = null,
    val approvedSelectionVersion: Int = 0,
    val isSelectionApproved: Boolean = false,
    val resultIdsJson: String = "[]",
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class GenerationHistoryRecord(
    val id: String,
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
)

data class UserPreferences(
    val activeProjectId: String? = null,
    val saveHistoryEnabled: Boolean = true,
    val exportToMediaStoreByDefault: Boolean = false,
    val excludePersonalPhotosFromCodeExports: Boolean = true,
    val lowMemoryProfileEnabled: Boolean = true,
    val savedPositivePrompt: String = "",
    val savedNegativePrompt: String = "",
    val promptHistoryJson: String = "[]"
)
