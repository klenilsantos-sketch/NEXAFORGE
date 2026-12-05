package com.nexaforge.studio.core.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

class PrivateImageStorage(private val rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "nexaforge_projects"))

    init {
        if (!rootDir.exists()) {
            rootDir.mkdirs()
        }
    }

    fun getProjectDir(projectId: String): File {
        val sanitizedId = sanitizeSegment(projectId)
        val target = File(rootDir, sanitizedId)
        ensureWithinRoot(target)
        if (!target.exists()) {
            target.mkdirs()
        }
        return target
    }

    fun getProjectSubdir(projectId: String, folderName: String): File {
        val projectDir = getProjectDir(projectId)
        val sanitizedFolder = sanitizeSegment(folderName)
        val subdir = File(projectDir, sanitizedFolder)
        ensureWithinRoot(subdir)
        if (!subdir.exists()) {
            subdir.mkdirs()
        }
        return subdir
    }

    fun savePrivateBytes(
        projectId: String,
        folderName: String,
        fileName: String,
        bytes: ByteArray
    ): File {
        val dir = getProjectSubdir(projectId, folderName)
        val safeName = sanitizeSegment(fileName)
        val file = File(dir, safeName)
        ensureWithinRoot(file)
        file.writeBytes(bytes)
        return file
    }

    fun deleteProjectStorage(projectId: String): Boolean {
        val sanitizedId = sanitizeSegment(projectId)
        val target = File(rootDir, sanitizedId)
        ensureWithinRoot(target)
        return if (target.exists()) target.deleteRecursively() else true
    }

    fun exportToMediaStore(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String = "image/png"
    ): Result<Uri> = runCatching {
        require(sourceFile.exists() && sourceFile.isFile) {
            "Arquivo de imagem de origem não existe: ${sourceFile.name}"
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/NexaForgeStudio"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val uri = resolver.insert(collection, values)
            ?: throw IOException("Falha ao criar entrada no MediaStore.")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IOException("Não foi possível abrir OutputStream do MediaStore.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }
            uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    private fun sanitizeSegment(segment: String): String {
        val cleaned = segment.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('.')
        require(cleaned.isNotBlank()) { "Identificador de caminho inválido." }
        return cleaned
    }

    private fun ensureWithinRoot(candidate: File) {
        val rootPath = rootDir.canonicalPath
        val candidatePath = candidate.canonicalPath
        if (candidatePath != rootPath && !candidatePath.startsWith("$rootPath${File.separator}")) {
            throw SecurityException("Acesso fora da raiz privada bloqueado: $candidatePath")
        }
    }
}
