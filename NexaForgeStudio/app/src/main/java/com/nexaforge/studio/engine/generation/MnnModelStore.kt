package com.nexaforge.studio.engine.generation

import android.content.Context
import java.io.File

data class ModelDirectoryStatus(
    val modelId: String,
    val directory: File,
    val isReady: Boolean,
    val missingFiles: List<String>,
    val vaeEncoderPresent: Boolean = false,
    val missingImg2ImgFiles: List<String> = emptyList()
) {
    val supportsImg2Img: Boolean
        get() = isReady && vaeEncoderPresent
}

/**
 * Gerencia a leitura honesta dos modelos SD 1.5 MNN em armazenamento privado.
 * Nunca inventa pesos nem retorna pronto se os arquivos .mnn reais não estiverem presentes.
 */
class MnnModelStore(
    private val context: Context,
    private val rootModelsDir: File = File(context.filesDir, "models/sd15")
) {
    private val tokenizerAssetPath = "mnn_sd15_tokenizer/tokenizer.mtok"

    fun getModelsRootDir(): File = rootModelsDir.apply { mkdirs() }

    fun getModelDir(modelId: String): File {
        val clean = sanitizeModelId(modelId)
        val root = getModelsRootDir().canonicalFile
        val target = File(root, clean).canonicalFile
        require(target.path.startsWith(root.path + File.separator)) {
            "Caminho inválido para modelId: $modelId"
        }
        return target
    }

    fun isNativeExecutablePresent(): Boolean {
        val nativeDir = context.applicationInfo?.nativeLibraryDir ?: return false
        return File(nativeDir, "libstable_diffusion_core.so").isFile
    }

    fun isTokenizerAssetPresent(): Boolean {
        val bundledPresent = runCatching {
            context.assets.open(tokenizerAssetPath).use { it.available() > 0 }
        }.getOrDefault(false)
        if (bundledPresent) return true
        val root = getModelsRootDir()
        return root.listFiles()?.any { dir ->
            dir.isDirectory && (
                isNonEmptyFile(File(dir, "tokenizer.json")) ||
                    isNonEmptyFile(File(dir, "tokenizer.mtok"))
                )
        } ?: false
    }

    fun listInstalledModelIds(): List<String> {
        val root = getModelsRootDir()
        val children = root.listFiles() ?: return emptyList()
        return children
            .filter { it.isDirectory }
            .map { it.name }
            .filter { inspectModelDirectory(it).isReady }
            .sorted()
    }

    fun listImg2ImgReadyModelIds(): List<String> {
        return listInstalledModelIds().filter { inspectModelDirectory(it).supportsImg2Img }
    }

    fun inspectModelDirectory(modelId: String): ModelDirectoryStatus {
        val dir = getModelDir(modelId)
        val missing = mutableListOf<String>()

        if (!dir.exists() || !dir.isDirectory) {
            missing += "Pasta do modelo ausente (${dir.absolutePath})"
            missing += listOf(
                "unet.mnn",
                "clip_v2.mnn",
                "vae_decoder.mnn",
                "tokenizer.json",
                "pos_emb.bin",
                "token_emb.bin"
            )
            return ModelDirectoryStatus(
                modelId = modelId,
                directory = dir,
                isReady = false,
                missingFiles = missing,
                vaeEncoderPresent = false,
                missingImg2ImgFiles = listOf("vae_encoder.mnn")
            )
        }

        validateMnnWithOptionalExternalWeight(dir, "unet.mnn", missing)
        validateMnnWithOptionalExternalWeight(dir, "vae_decoder.mnn", missing)

        // libstable_diffusion_core.so (xororz/local-dream) exige clip_v2.mnn + pos_emb.bin + token_emb.bin + tokenizer.json
        val hasClipV2 = isNonEmptyFile(File(dir, "clip_v2.mnn"))
        val hasLegacyClip = isNonEmptyFile(File(dir, "clip.mnn")) ||
            isNonEmptyFile(File(dir, "clip_skip_1.mnn")) ||
            isNonEmptyFile(File(dir, "text_encoder.mnn"))

        if (hasClipV2) {
            validateExternalWeightIfStub(dir, "clip_v2.mnn", missing)
            if (!isNonEmptyFile(File(dir, "pos_emb.bin"))) missing += "pos_emb.bin"
            if (!isNonEmptyFile(File(dir, "token_emb.bin"))) missing += "token_emb.bin"
            if (!isNonEmptyFile(File(dir, "tokenizer.json"))) missing += "tokenizer.json"
        } else if (hasLegacyClip) {
            if (!isNonEmptyFile(File(dir, "tokenizer.json")) &&
                !isNonEmptyFile(File(dir, "tokenizer.mtok")) &&
                !hasBundledMtokAsset()
            ) {
                missing += "tokenizer.json (ou tokenizer.mtok)"
            }
            if (!isNonEmptyFile(File(dir, "pos_emb.bin"))) missing += "pos_emb.bin"
            if (!isNonEmptyFile(File(dir, "token_emb.bin"))) missing += "token_emb.bin"
        } else {
            missing += "clip_v2.mnn"
            if (!isNonEmptyFile(File(dir, "pos_emb.bin"))) missing += "pos_emb.bin"
            if (!isNonEmptyFile(File(dir, "token_emb.bin"))) missing += "token_emb.bin"
            if (!isNonEmptyFile(File(dir, "tokenizer.json"))) missing += "tokenizer.json"
        }

        val missingImg2Img = mutableListOf<String>()
        val vaeEncoder = File(dir, "vae_encoder.mnn")
        if (!isNonEmptyFile(vaeEncoder)) {
            missingImg2Img += "vae_encoder.mnn"
        } else {
            validateExternalWeightIfStub(dir, "vae_encoder.mnn", missingImg2Img)
        }
        val hasVaeEncoder = missingImg2Img.isEmpty()

        return ModelDirectoryStatus(
            modelId = modelId,
            directory = dir,
            isReady = missing.isEmpty(),
            missingFiles = missing,
            vaeEncoderPresent = hasVaeEncoder,
            missingImg2ImgFiles = missingImg2Img
        )
    }

    fun ensureTokenizerInModelDir(modelId: String): Boolean {
        val dir = getModelDir(modelId)
        if (!dir.isDirectory) return false
        if (isNonEmptyFile(File(dir, "tokenizer.json"))) return true
        val target = File(dir, "tokenizer.mtok")
        if (isNonEmptyFile(target)) return true
        return runCatching {
            context.assets.open(tokenizerAssetPath).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            isNonEmptyFile(target)
        }.getOrDefault(false)
    }

    private fun isNonEmptyFile(file: File): Boolean = file.isFile && file.length() > 0L

    private fun hasBundledMtokAsset(): Boolean = runCatching {
        context.assets.open(tokenizerAssetPath).use { it.available() > 0 }
    }.getOrDefault(false)

    private fun validateMnnWithOptionalExternalWeight(
        dir: File,
        mnnName: String,
        missing: MutableList<String>
    ) {
        val mnnFile = File(dir, mnnName)
        if (!isNonEmptyFile(mnnFile)) {
            missing += mnnName
            return
        }
        validateExternalWeightIfStub(dir, mnnName, missing)
    }

    private fun validateExternalWeightIfStub(
        dir: File,
        mnnName: String,
        missing: MutableList<String>
    ) {
        val mnnFile = File(dir, mnnName)
        // Pacotes xororz/sd-mnn separam grafo (< 5 MB em .mnn) e pesos em <nome>.mnn.weight
        val weightFile = File(dir, "$mnnName.weight")
        if (mnnFile.length() < 5L * 1024L * 1024L && weightFile.exists() && weightFile.length() <= 0L) {
            missing += "$mnnName.weight"
        } else if (mnnFile.length() < 3L * 1024L * 1024L && !weightFile.exists()) {
            missing += "$mnnName.weight"
        }
    }

    private fun sanitizeModelId(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && !trimmed.contains("..") && !trimmed.contains("/") && !trimmed.contains("\\")) {
            "Identificador de modelo inválido: '$raw'"
        }
        return trimmed
    }
}
