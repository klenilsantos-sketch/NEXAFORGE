package com.nexaforge.studio.data.repository

import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.db.HistoryEntity
import com.nexaforge.studio.data.db.ProjectDao
import com.nexaforge.studio.data.db.ProjectEntity
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.UserPreferences
import com.nexaforge.studio.prompt.PromptWeightEditor
import com.nexaforge.studio.prompt.SavedPromptEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val preferencesStore: AppPreferencesStore,
    private val privateImageStorage: PrivateImageStorage
) {
    val preferencesFlow: Flow<UserPreferences> = preferencesStore.preferencesFlow

    val allProjectsFlow: Flow<List<ProjectRecord>> = projectDao
        .observeAllProjects()
        .map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeProjectFlow: Flow<ProjectRecord?> = preferencesFlow
        .map { it.activeProjectId }
        .flatMapLatest { activeId ->
            if (activeId.isNullOrBlank()) {
                flowOf(null)
            } else {
                projectDao.observeProjectById(activeId).map { it?.toDomain() }
            }
        }

    val allHistoryFlow: Flow<List<GenerationHistoryRecord>> = projectDao
        .observeAllHistory()
        .map { list -> list.map { it.toDomain() } }

    suspend fun createProject(name: String): ProjectRecord {
        val cleanName = name.trim().ifBlank { "Projeto sem título" }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val record = ProjectRecord(
            id = id,
            name = cleanName,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        privateImageStorage.getProjectDir(id)
        projectDao.upsertProject(ProjectEntity.fromDomain(record))
        preferencesStore.setActiveProjectId(id)
        return record
    }

    suspend fun openProject(projectId: String): ProjectRecord? {
        val existing = projectDao.getProjectById(projectId)?.toDomain() ?: return null
        preferencesStore.setActiveProjectId(existing.id)
        return existing
    }

    suspend fun closeActiveProject() {
        preferencesStore.setActiveProjectId(null)
    }

    suspend fun reopenLastProject(): ProjectRecord? {
        val activeId = preferencesStore.getSnapshot().activeProjectId ?: return null
        return projectDao.getProjectById(activeId)?.toDomain()
    }

    suspend fun saveProject(record: ProjectRecord): ProjectRecord {
        val updated = record.copy(updatedAtMillis = System.currentTimeMillis())
        projectDao.upsertProject(ProjectEntity.fromDomain(updated))
        return updated
    }

    suspend fun deleteProject(projectId: String) {
        val activeId = preferencesStore.getSnapshot().activeProjectId
        if (activeId == projectId) {
            preferencesStore.setActiveProjectId(null)
        }
        projectDao.deleteProjectById(projectId)
        privateImageStorage.deleteProjectStorage(projectId)
    }

    suspend fun recordHistoryIfAllowed(entry: GenerationHistoryRecord): Boolean {
        val prefs = preferencesStore.getSnapshot()
        if (!prefs.saveHistoryEnabled) {
            return false
        }
        projectDao.insertHistory(HistoryEntity.fromDomain(entry))
        return true
    }

    suspend fun saveStudioPrompt(positive: String, negative: String): List<SavedPromptEntry> {
        val cleanPos = positive.trim()
        val cleanNeg = negative.trim()
        val currentSnapshot = preferencesStore.getSnapshot()
        val existingHistory = PromptWeightEditor.decodeHistoryJson(currentSnapshot.promptHistoryJson)
        val updatedHistory = if (cleanPos.isNotBlank() || cleanNeg.isNotBlank()) {
            val newEntry = SavedPromptEntry(
                positive = cleanPos,
                negative = cleanNeg,
                savedAtMillis = System.currentTimeMillis()
            )
            (listOf(newEntry) + existingHistory.filterNot {
                it.positive == cleanPos && it.negative == cleanNeg
            }).take(15)
        } else {
            existingHistory
        }
        val historyJson = PromptWeightEditor.encodeHistoryJson(updatedHistory)
        preferencesStore.saveStudioPrompt(cleanPos, cleanNeg, historyJson)
        return updatedHistory
    }

    suspend fun setExcludePersonalPhotosFromCodeExports(enabled: Boolean) {
        preferencesStore.setExcludePersonalPhotosFromCodeExports(enabled)
    }

    suspend fun restorePreferencesSnapshot(
        saveHistoryEnabled: Boolean,
        exportToMediaStoreByDefault: Boolean,
        excludePersonalPhotosFromCodeExports: Boolean,
        lowMemoryProfileEnabled: Boolean,
        savedPositivePrompt: String,
        savedNegativePrompt: String
    ) {
        preferencesStore.setSaveHistoryEnabled(saveHistoryEnabled)
        preferencesStore.setExportToMediaStoreByDefault(exportToMediaStoreByDefault)
        preferencesStore.setExcludePersonalPhotosFromCodeExports(excludePersonalPhotosFromCodeExports)
        preferencesStore.setLowMemoryProfileEnabled(lowMemoryProfileEnabled)
        if (savedPositivePrompt.isNotBlank() || savedNegativePrompt.isNotBlank()) {
            saveStudioPrompt(savedPositivePrompt, savedNegativePrompt)
        }
    }

    suspend fun clearAllHistory() {
        projectDao.clearAllHistory()
    }
}
