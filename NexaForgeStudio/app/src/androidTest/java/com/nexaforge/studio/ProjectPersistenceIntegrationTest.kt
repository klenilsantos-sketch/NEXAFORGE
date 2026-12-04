package com.nexaforge.studio

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.db.NexaDatabase
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProjectPersistenceIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: NexaDatabase
    private lateinit var tempDir: File
    private lateinit var preferencesStore: AppPreferencesStore
    private lateinit var repository: ProjectRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NexaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "test_etapa3_${System.nanoTime()}").apply { mkdirs() }
        preferencesStore = AppPreferencesStore(
            PreferenceDataStoreFactory.create { File(tempDir, "prefs.preferences_pb") }
        )
        repository = ProjectRepository(
            projectDao = database.projectDao(),
            preferencesStore = preferencesStore,
            privateImageStorage = PrivateImageStorage(File(tempDir, "projects"))
        )
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun createCloseReopenProject_preservesAllProjectFieldsWithoutLoss() = runTest {
        val created = repository.createProject("Ensaio Galaxy A17")
        val savedWithMasks = repository.saveProject(
            created.copy(
                originalImagePath = "/private/original.png",
                approvedSelectionVersion = 2,
                isSelectionApproved = true
            )
        )

        repository.closeActiveProject()
        assertNull(repository.activeProjectFlow.first())

        val reopened = repository.openProject(savedWithMasks.id)
        assertNotNull(reopened)
        assertEquals("Ensaio Galaxy A17", reopened!!.name)
        assertEquals("/private/original.png", reopened.originalImagePath)
        assertEquals(2, reopened.approvedSelectionVersion)
        assertTrue(reopened.isSelectionApproved)
    }

    @Test
    fun historyPersistence_respectsUserPrivacyPreference() = runTest {
        val project = repository.createProject("Teste Histórico")
        preferencesStore.setSaveHistoryEnabled(false)

        val savedWhenDisabled = repository.recordHistoryIfAllowed(
            GenerationHistoryRecord(
                id = "h1",
                projectId = project.id,
                promptPositive = "portrait",
                promptNegative = "blurry",
                weightsSummary = "1.0",
                modelId = "sd15-cpu",
                parametersJson = "{}",
                seed = 42L,
                mode = "TXT2IMG",
                outputImageUri = null,
                createdAtMillis = 1_000L
            )
        )
        assertFalse(savedWhenDisabled)
        assertTrue(repository.allHistoryFlow.first().isEmpty())

        preferencesStore.setSaveHistoryEnabled(true)
        val savedWhenEnabled = repository.recordHistoryIfAllowed(
            GenerationHistoryRecord(
                id = "h2",
                projectId = project.id,
                promptPositive = "portrait",
                promptNegative = "blurry",
                weightsSummary = "(eyes:1.3)",
                modelId = "sd15-cpu",
                parametersJson = "{}",
                seed = 99L,
                mode = "TXT2IMG",
                outputImageUri = "file:///result.png",
                createdAtMillis = 2_000L
            )
        )
        assertTrue(savedWhenEnabled)
        assertEquals(1, repository.allHistoryFlow.first().size)
    }
}
