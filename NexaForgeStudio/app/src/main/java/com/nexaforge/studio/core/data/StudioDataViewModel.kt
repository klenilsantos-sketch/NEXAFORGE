package com.nexaforge.studio.core.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.UserPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StudioDataViewModel(
    private val projectRepository: ProjectRepository,
    private val preferencesStore: AppPreferencesStore
) : ViewModel() {

    val activeProject: StateFlow<ProjectRecord?> = projectRepository.activeProjectFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val projects: StateFlow<List<ProjectRecord>> = projectRepository.allProjectsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<GenerationHistoryRecord>> = projectRepository.allHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferences: StateFlow<UserPreferences> = projectRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun createProject(name: String, onCreated: (ProjectRecord) -> Unit = {}) {
        viewModelScope.launch {
            val created = projectRepository.createProject(name)
            onCreated(created)
        }
    }

    fun openProject(projectId: String, onOpened: (ProjectRecord?) -> Unit = {}) {
        viewModelScope.launch {
            val opened = projectRepository.openProject(projectId)
            onOpened(opened)
        }
    }

    fun closeActiveProject() {
        viewModelScope.launch {
            projectRepository.closeActiveProject()
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            projectRepository.clearAllHistory()
        }
    }

    fun setSaveHistoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setSaveHistoryEnabled(enabled)
        }
    }

    fun setExportToMediaStoreByDefault(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setExportToMediaStoreByDefault(enabled)
        }
    }

    fun setExcludePersonalPhotosFromCodeExports(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setExcludePersonalPhotosFromCodeExports(enabled)
        }
    }

    fun setLowMemoryProfileEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setLowMemoryProfileEnabled(enabled)
        }
    }

    class Factory(
        private val projectRepository: ProjectRepository,
        private val preferencesStore: AppPreferencesStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(StudioDataViewModel::class.java)) {
                return StudioDataViewModel(projectRepository, preferencesStore) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
