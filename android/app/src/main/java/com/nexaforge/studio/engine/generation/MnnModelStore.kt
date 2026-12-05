package com.nexaforge.studio.engine.generation

import android.content.Context
import org.json.JSONObject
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

data class EngineRequirementsInspection(
    val installedModelIds: List<String>,
    val img2imgReadyModelIds: List<String>,
    val nativeExecutablePresent: Boolean,
    val tokenizerAssetPresent: Boolean
)

/**
 * Gerencia a leitura e validação honesta dos modelos SD 1.5 MNN em armazenamento privado.
 * Nunca inventa pesos nem retorna pronto se os arquivos .mnn/.bin/tokenizer reais não estiverem presentes e íntegros.
 */
class MnnModelStore(
    private val context: Context,
    private val rootModelsDir: File = File(context.filesDir, "models/sd15")
) {
    private val tokenizerJsonAssetPath = "mnn_sd15_tokenizer/tokenizer.json"
    private val tokenizerMtokAssetPath = "mnn_sd15_tokenizer/tokenizer.mtok"

    companion object {
        private const val MIN_POS_EMB_BYTES = 100L * 1024L
        private const val MIN_TOKEN_EMB_BYTES = 1024L * 1024L
        private const val MIN_TOKENIZER_JSON_BYTES = 1024L
    }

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
        val nativeDir = context.applicationInfo?.nativeLibraryDir
        if (!nativeDir.isNullOrBlank() && File(nativeDir, "libstable_diffusion_core.so").isFile) {
            return true
        }
        return try {
            runCatching { System.loadLibrary("c++_shared") }
            System.loadLibrary("stable_diffusion_core")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun isTokenizerAssetPresent(): Boolean {
        if (hasBundledTokenizerJsonAsset()) return true
        val root = getModelsRootDir()
        return root.listFiles()?.any { dir ->
            dir.isDirectory && isValidTokenizerJson(File(dir, "tokenizer.json"))
        } ?: false
    }

    fun inspectRequirements(): EngineRequirementsInspection {
        val installed = listInstalledModelIds()
        val img2imgReady = installed.filter { inspectModelDirectory(it).supportsImg2Img }
        return EngineRequirementsInspection(
            installedModelIds = installed,
            img2imgReadyModelIds = img2imgReady,
            nativeExecutablePresent = isNativeExecutablePresent(),
            tokenizerAssetPresent = isTokenizerAssetPresent()
        )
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

        // libstable_diffusion_core.so (xororz/local-dream / MagicWX) exige clip_v2.mnn + pos_emb.bin + token_emb.bin + tokenizer.json
        val hasClipV2 = isNonEmptyFile(File(dir, "clip_v2.mnn"))
        val hasLegacyClip = isNonEmptyFile(File(dir, "clip.mnn")) ||
            isNonEmptyFile(File(dir, "clip_skip_1.mnn")) ||
            isNonEmptyFile(File(dir, "text_encoder.mnn"))

        if (hasClipV2) {
            validateExternalWeightIfStub(dir, "clip_v2.mnn", missing)
        } else if (hasLegacyClip) {
            missing += "clip_v2.mnn (obrigatório para SD 1.5 CPU; encontrado apenas legado)"
        } else {
            missing += "clip_v2.mnn"
        }

        validateBinaryWeightFile(dir, "pos_emb.bin", MIN_POS_EMB_BYTES, missing)
        validateBinaryWeightFile(dir, "token_emb.bin", MIN_TOKEN_EMB_BYTES, missing)
        validateTokenizerPresence(dir, allowBundledJsonFallback = true, missing = missing)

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

        val jsonTarget = File(dir, "tokenizer.json")
        if (!isValidTokenizerJson(jsonTarget) && hasBundledTokenizerJsonAsset()) {
            runCatching {
                context.assets.open(tokenizerJsonAssetPath).use { input ->
                    jsonTarget.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }

        val mtokTarget = File(dir, "tokenizer.mtok")
        if (!isNonEmptyFile(mtokTarget) && hasBundledMtokAsset()) {
            runCatching {
                context.assets.open(tokenizerMtokAssetPath).use { input ->
                    mtokTarget.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }

        return isValidTokenizerJson(jsonTarget)
    }

    private fun validateTokenizerPresence(
        dir: File,
        allowBundledJsonFallback: Boolean,
        missing: MutableList<String>
    ) {
        val jsonFile = File(dir, "tokenizer.json")
        if (jsonFile.exists()) {
            if (!isValidTokenizerJson(jsonFile)) {
                missing += "tokenizer.json (arquivo corrompido ou JSON inválido)"
            }
            return
        }
        if (allowBundledJsonFallback && hasBundledTokenizerJsonAsset()) {
            return
        }
        missing += "tokenizer.json"
    }

    private fun validateBinaryWeightFile(
        dir: File,
        fileName: String,
        minBytes: Long,
        missing: MutableList<String>
    ) {
        val file = File(dir, fileName)
        if (!isNonEmptyFile(file)) {
            missing += fileName
        } else if (file.length() < minBytes) {
            missing += "$fileName (tamanho inesperado: ${file.length()} bytes)"
        }
    }

    private fun isValidTokenizerJson(file: File): Boolean {
        if (!file.isFile || file.length() < MIN_TOKENIZER_JSON_BYTES) return false
        return runCatching {
            val prefixBytes = ByteArray(256)
            val count = file.inputStream().use { it.read(prefixBytes) }
            if (count <= 0) return false
            val prefix = String(prefixBytes, 0, count, Charsets.UTF_8).trimStart()
            if (!prefix.startsWith("{")) return false
            if (file.length() <= 6L * 1024L * 1024L) {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                obj.has("model") || obj.has("added_tokens")
            } else {
                true
            }
        }.getOrDefault(false)
    }

    private fun isNonEmptyFile(file: File): Boolean = file.isFile && file.length() > 0L

    private fun hasBundledTokenizerJsonAsset(): Boolean = runCatching {
        context.assets.open(tokenizerJsonAssetPath).use { input ->
            val buf = ByteArray(32)
            val n = input.read(buf)
            n > 0 && String(buf, 0, n, Charsets.UTF_8).trimStart().startsWith("{")
        }
    }.getOrDefault(false)

    private fun hasBundledMtokAsset(): Boolean = runCatching {
        context.assets.open(tokenizerMtokAssetPath).use { it.available() > 0 }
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
