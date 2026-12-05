/*
 * Adapted from MagicWX (`com.qihao.open.rwkv.model.ModelDownloader`) and Local Dream (`xororz/local-dream`).
 * Licenses: PolyForm Noncommercial License 1.0.0 (MagicWX) / CC BY-NC 4.0 (Local Dream).
 *
 * Downloads free open-source MNN SD 1.5 CPU weights (`xororz/sd-mnn`) and optional local
 * segmentation weights directly from Hugging Face (`huggingface.co`) with automatic fallback
 * to `hf-mirror.com` and HTTP Range resume. Zero external/paid APIs or API keys required.
 */
package com.nexaforge.studio.engine.generation

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

data class DownloadableModelSpec(
    val id: String,
    val displayName: String,
    val version: String,
    val format: String,
    val approximateSizeMb: Long,
    val license: String,
    val primaryUrl: String,
    val mirrorUrl: String,
    val isArchiveZip: Boolean,
    val targetSubdir: String,
    val aiCategoryDefinition: String = "Difusão Base CPU",
    val shortDescription: String = "",
    val hasBuiltInSafetyChecker: Boolean = false
)

data class ModelDownloadProgress(
    val modelId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val phaseLabel: String
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ModelDownloadResult(
    val success: Boolean,
    val modelId: String,
    val installedDir: File,
    val message: String
)

class MnnModelDownloader(
    private val context: Context,
    private val modelStore: MnnModelStore
) {
    companion object {
        private const val TEMP_SUFFIX = ".downloading"
        private const val BUFFER_BYTES = 64 * 1024
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_REDIRECTS = 5

        private val ALLOWED_HOSTS = setOf(
            "huggingface.co",
            "hf-mirror.com",
            "storage.googleapis.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "cdn-lfs.hf.co",
            "cdn-lfs-us-1.hf.co",
            "cas-bridge.xethub.hf.co"
        )

        val OFFICIAL_FREE_CATALOG: List<DownloadableModelSpec> = listOf(
            DownloadableModelSpec(
                id = "absoluterealitycpu",
                displayName = "epiCRealism Photo / Absolute Reality (CPU MNN)",
                version = "v1.8.1-mnn-cpu",
                format = ".zip (unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json)",
                approximateSizeMb = 1136L,
                license = "CreativeML Open RAIL-M (Sem safety checker)",
                primaryUrl = "https://huggingface.co/xororz/sd-mnn/resolve/main/AbsoluteReality.zip",
                mirrorUrl = "https://hf-mirror.com/xororz/sd-mnn/resolve/main/AbsoluteReality.zip",
                isArchiveZip = true,
                targetSubdir = "sd15/absoluterealitycpu",
                aiCategoryDefinition = "Imagem Realista",
                shortDescription = "Geração e edição fotorrealista cinematográfica em CPU ARM64."
            ),
            DownloadableModelSpec(
                id = "chilloutmixcpu",
                displayName = "Realistic Vision Hyper / ChilloutMix (Retratos CPU MNN)",
                version = "v1-mnn-cpu",
                format = ".zip (unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json)",
                approximateSizeMb = 1136L,
                license = "CreativeML Open RAIL-M (Sem safety checker)",
                primaryUrl = "https://huggingface.co/xororz/sd-mnn/resolve/main/ChilloutMix.zip",
                mirrorUrl = "https://hf-mirror.com/xororz/sd-mnn/resolve/main/ChilloutMix.zip",
                isArchiveZip = true,
                targetSubdir = "sd15/chilloutmixcpu",
                aiCategoryDefinition = "Imagem Realista",
                shortDescription = "Retratos humanos realistas mantendo traços faciais, estrutura e transições de idade."
            ),
            DownloadableModelSpec(
                id = "qteamixcpu",
                displayName = "Mo-Di Diffusion 3D / QteaMix (Imagem 3D Animação CGI)",
                version = "v1-mnn-cpu",
                format = ".zip (unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json)",
                approximateSizeMb = 1136L,
                license = "CreativeML Open RAIL-M (Sem safety checker)",
                primaryUrl = "https://huggingface.co/xororz/sd-mnn/resolve/main/QteaMix.zip",
                mirrorUrl = "https://hf-mirror.com/xororz/sd-mnn/resolve/main/QteaMix.zip",
                isArchiveZip = true,
                targetSubdir = "sd15/qteamixcpu",
                aiCategoryDefinition = "Imagem 3D (Animação CGI)",
                shortDescription = "Cria e transforma fotos em imagens 3D estilo filme de animação CGI na CPU."
            ),
            DownloadableModelSpec(
                id = "cuteyukimixcpu",
                displayName = "Redshift 3D Render / CuteYukiMix (Imagem 3D Render PBR)",
                version = "v1-mnn-cpu",
                format = ".zip (unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json)",
                approximateSizeMb = 1136L,
                license = "CreativeML Open RAIL-M (Sem safety checker)",
                primaryUrl = "https://huggingface.co/xororz/sd-mnn/resolve/main/CuteYukiMix.zip",
                mirrorUrl = "https://hf-mirror.com/xororz/sd-mnn/resolve/main/CuteYukiMix.zip",
                isArchiveZip = true,
                targetSubdir = "sd15/cuteyukimixcpu",
                aiCategoryDefinition = "Imagem 3D (Render PBR)",
                shortDescription = "Gera imagens 3D CGI estilo Octane/Redshift com materiais PBR e iluminação."
            ),
            DownloadableModelSpec(
                id = "anythingv5cpu",
                displayName = "LCM-Tiny-SD / Anything V5.0 (Base Rápida CPU MNN)",
                version = "v5.0-mnn-cpu",
                format = ".zip (unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json)",
                approximateSizeMb = 1136L,
                license = "CreativeML Open RAIL-M (Sem safety checker)",
                primaryUrl = "https://huggingface.co/xororz/sd-mnn/resolve/main/AnythingV5.zip",
                mirrorUrl = "https://hf-mirror.com/xororz/sd-mnn/resolve/main/AnythingV5.zip",
                isArchiveZip = true,
                targetSubdir = "sd15/anythingv5cpu",
                aiCategoryDefinition = "Difusão Base Rápida",
                shortDescription = "Motor base leve em CPU ARM64 para geração rápida e variações."
            ),
            DownloadableModelSpec(
                id = "lama_inpaint",
                displayName = "LaMa Inpaint Neural (Remoção de Objetos ONNX)",
                version = "fp32-onnx",
                format = ".onnx",
                approximateSizeMb = 199L,
                license = "Apache-2.0 (Sem safety checker)",
                primaryUrl = "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
                mirrorUrl = "https://hf-mirror.com/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
                isArchiveZip = false,
                targetSubdir = "local_ai",
                aiCategoryDefinition = "Remoção & Reconstrução",
                shortDescription = "Remove objetos indesejados (como buquês) reconstruindo mãos e fundo."
            ),
            DownloadableModelSpec(
                id = "selfie_multiclass_256x256",
                displayName = "MediaPipe Selfie Multiclass (IA 1 opcional)",
                version = "256x256 float32",
                format = ".tflite",
                approximateSizeMb = 16L,
                license = "Apache-2.0",
                primaryUrl = "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite",
                mirrorUrl = "https://huggingface.co/qualcomm/MediaPipe-Selfie-Segmentation/resolve/main/selfie_multiclass_256x256.tflite",
                isArchiveZip = false,
                targetSubdir = "local_ai"
            ),
            DownloadableModelSpec(
                id = "hair_segmenter",
                displayName = "MediaPipe Hair Segmenter (IA 1 opcional)",
                version = "float32",
                format = ".tflite",
                approximateSizeMb = 14L,
                license = "Apache-2.0",
                primaryUrl = "https://storage.googleapis.com/mediapipe-models/image_segmenter/hair_segmenter/float32/latest/hair_segmenter.tflite",
                mirrorUrl = "https://huggingface.co/qualcomm/MediaPipe-Selfie-Segmentation/resolve/main/hair_segmenter.tflite",
                isArchiveZip = false,
                targetSubdir = "local_ai"
            ),
            DownloadableModelSpec(
                id = "u2net_human_seg",
                displayName = "U2-Net Human Matting (IA 2 opcional)",
                version = "v0.0.0",
                format = ".onnx",
                approximateSizeMb = 176L,
                license = "Apache-2.0",
                primaryUrl = "https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2net_human_seg.onnx",
                mirrorUrl = "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model.onnx",
                isArchiveZip = false,
                targetSubdir = "local_ai"
            )
        )
    }

    suspend fun downloadModel(
        spec: DownloadableModelSpec,
        preferMirrorFirst: Boolean = false,
        onProgress: (ModelDownloadProgress) -> Unit = {}
    ): ModelDownloadResult = withContext(Dispatchers.IO) {
        val targetDir = if (spec.targetSubdir.startsWith("sd15/")) {
            modelStore.getModelDir(spec.id)
        } else {
            File(context.filesDir, "models/${spec.targetSubdir}")
        }
        targetDir.mkdirs()

        val rawName = URL(spec.primaryUrl).path.substringAfterLast("/").ifBlank { "${spec.id}.bin" }
        val tempFile = File(targetDir, "$rawName$TEMP_SUFFIX")
        val finalFile = File(targetDir, rawName)

        val candidates = if (preferMirrorFirst) {
            listOf(spec.mirrorUrl, spec.primaryUrl)
        } else {
            listOf(spec.primaryUrl, spec.mirrorUrl)
        }

        var lastError: String = "Falha desconhecida ao baixar modelo."
        for (urlStr in candidates) {
            coroutineContext.ensureActive()
            if (!isAllowedUrl(urlStr)) {
                lastError = "Host não autorizado: $urlStr"
                continue
            }
            val downloadedOk = downloadWithResume(spec.id, urlStr, tempFile, finalFile, onProgress)
            if (downloadedOk) {
                if (isHtmlErrorPayload(finalFile)) {
                    finalFile.delete()
                    lastError = "O servidor retornou uma página HTML de erro em vez dos pesos binários ($urlStr)."
                    continue
                }
                if (spec.isArchiveZip) {
                    if (!isZipArchiveMagic(finalFile)) {
                        finalFile.delete()
                        lastError = "O arquivo baixado de $urlStr não é um pacote ZIP válido (assinatura PK ausente)."
                        continue
                    }
                    onProgress(
                        ModelDownloadProgress(
                            modelId = spec.id,
                            bytesDownloaded = finalFile.length(),
                            totalBytes = finalFile.length(),
                            phaseLabel = "Extraindo pesos .mnn de ${finalFile.name}..."
                        )
                    )
                    extractZipFlattenNested(finalFile, targetDir)
                    finalFile.delete()
                    modelStore.ensureTokenizerInModelDir(spec.id)
                    val readiness = modelStore.inspectModelDirectory(spec.id)
                    return@withContext if (readiness.isReady) {
                        ModelDownloadResult(
                            success = true,
                            modelId = spec.id,
                            installedDir = targetDir,
                            message = "${spec.displayName} baixado e validado em ${targetDir.absolutePath}."
                        )
                    } else {
                        ModelDownloadResult(
                            success = false,
                            modelId = spec.id,
                            installedDir = targetDir,
                            message = "ZIP extraído, mas arquivos ausentes/corrompidos: ${readiness.missingFiles.joinToString(", ")}"
                        )
                    }
                } else {
                    if (finalFile.length() < 128L * 1024L) {
                        finalFile.delete()
                        lastError = "Arquivo binário baixado é muito pequeno (${finalFile.length()} bytes) para ser um peso válido."
                        continue
                    }
                    return@withContext ModelDownloadResult(
                        success = true,
                        modelId = spec.id,
                        installedDir = targetDir,
                        message = "${spec.displayName} salvo e validado em ${finalFile.absolutePath}."
                    )
                }
            } else {
                lastError = "Falha ao baixar de $urlStr (tentando próximo mirror se houver)."
            }
        }

        ModelDownloadResult(
            success = false,
            modelId = spec.id,
            installedDir = targetDir,
            message = lastError
        )
    }

    private suspend fun downloadWithResume(
        modelId: String,
        urlStr: String,
        tempFile: File,
        finalFile: File,
        onProgress: (ModelDownloadProgress) -> Unit
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
            var currentUrl = urlStr
            var redirects = 0
            var code: Int

            while (true) {
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location") ?: return false
                    val resolved = URL(URL(currentUrl), location).toString()
                    if (!isAllowedUrl(resolved) || redirects >= MAX_REDIRECTS) {
                        return false
                    }
                    currentUrl = resolved
                    redirects++
                    continue
                }
                break
            }

            if (code == 416) {
                tempFile.renameTo(finalFile)
                return true
            }
            if (code !in 200..299 && code != 206) {
                return false
            }

            val append = (code == 206 && existingBytes > 0L)
            val contentLen = conn.contentLengthLong
            val totalExpected = if (contentLen > 0L) {
                if (append) existingBytes + contentLen else contentLen
            } else {
                0L
            }

            var downloaded = if (append) existingBytes else 0L
            conn.inputStream.use { input ->
                FileOutputStream(tempFile, append).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(
                            ModelDownloadProgress(
                                modelId = modelId,
                                bytesDownloaded = downloaded,
                                totalBytes = totalExpected,
                                phaseLabel = "Baixando de fonte gratuita (${URL(currentUrl).host})..."
                            )
                        )
                    }
                }
            }
            if (finalFile.exists()) finalFile.delete()
            tempFile.renameTo(finalFile)
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun isZipArchiveMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            val magic = ByteArray(4)
            val count = file.inputStream().use { it.read(magic) }
            count >= 2 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()
        }.getOrDefault(false)
    }

    private fun isHtmlErrorPayload(file: File): Boolean {
        if (!file.isFile || file.length() == 0L) return true
        return runCatching {
            val header = ByteArray(128)
            val count = file.inputStream().use { it.read(header) }
            if (count <= 0) return true
            val text = String(header, 0, count, Charsets.UTF_8).trimStart().lowercase()
            text.startsWith("<!doctype") || text.startsWith("<html") || text.startsWith("<head")
        }.getOrDefault(false)
    }

    private fun extractZipFlattenNested(zipFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalFile
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(BUFFER_BYTES)
            while (entry != null) {
                if (!entry.isDirectory) {
                    // Flattens e.g. AnythingV5/unet.mnn -> targetDir/unet.mnn
                    val leafName = File(entry.name).name
                    val outFile = File(canonicalTarget, leafName).canonicalFile
                    require(outFile.path.startsWith(canonicalTarget.path + File.separator)) {
                        "Entrada ZIP insegura bloqueada: ${entry.name}"
                    }
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val count = zis.read(buffer)
                            if (count <= 0) break
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun isAllowedUrl(raw: String): Boolean {
        return runCatching {
            val parsed = URL(raw)
            parsed.protocol.equals("https", ignoreCase = true) && ALLOWED_HOSTS.contains(parsed.host)
        }.getOrDefault(false)
    }
}
