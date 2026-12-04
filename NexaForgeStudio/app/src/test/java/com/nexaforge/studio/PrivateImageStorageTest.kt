package com.nexaforge.studio

import com.nexaforge.studio.core.storage.PrivateImageStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrivateImageStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun savePrivateBytes_andDeleteProject_keepsFilesIsolatedWithinProjectRoot() {
        val storage = PrivateImageStorage(tempFolder.root)
        val file = storage.savePrivateBytes(
            projectId = "proj-001",
            folderName = "original",
            fileName = "photo.png",
            bytes = byteArrayOf(1, 2, 3, 4)
        )

        assertTrue(file.exists())
        assertEquals(4, file.readBytes().size)
        assertTrue(file.canonicalPath.startsWith(tempFolder.root.canonicalPath))

        assertTrue(storage.deleteProjectStorage("proj-001"))
        assertFalse(file.exists())
    }

    @Test
    fun sanitizeSegment_preventsPathTraversal() {
        val storage = PrivateImageStorage(tempFolder.root)
        val file = storage.savePrivateBytes(
            projectId = "../../escape",
            folderName = "../masks",
            fileName = "../evil.png",
            bytes = byteArrayOf(9, 8)
        )

        assertTrue(file.exists())
        assertTrue(file.canonicalPath.startsWith(tempFolder.root.canonicalPath))
    }
}
