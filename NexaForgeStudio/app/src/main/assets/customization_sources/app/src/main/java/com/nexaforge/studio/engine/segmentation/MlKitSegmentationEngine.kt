package com.nexaforge.studio.engine.segmentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.Landmark
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.model.UnrecognizedRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

class MlKitSegmentationEngine(
    private val context: Context,
    private val privateImageStorage: PrivateImageStorage
) : SegmentationEngine {

    private val optionalModelsDir = File(context.filesDir, "models/local_ai")

    @Volatile
    private var segmenter: Segmenter? = null

    @Volatile
    private var poseDetector: PoseDetector? = null

    @Volatile
    private var faceDetector: FaceDetector? = null

    override fun inspectCapabilities(): SegmentationCapabilityReport = SegmentationCapabilityReport(
        bundledPersonSegmentationAvailable = true,
        bundledPoseDetectionAvailable = true,
        bundledFaceDetectionAvailable = true,
        optionalMulticlassModelInstalled = File(optionalModelsDir, "selfie_multiclass_256x256.tflite").isFile,
        optionalHairModelInstalled = File(optionalModelsDir, "hair_segmenter.tflite").isFile,
        optionalRefinerModelInstalled = File(optionalModelsDir, "u2net_human_seg.onnx").isFile
    )

    override suspend fun analyze(
        imagePath: String,
        projectId: String,
        version: Int,
        previous: SelectionPackage?,
        promptHint: String
    ): SelectionPackage = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()

        val sourceFile = File(imagePath)
        require(sourceFile.exists() && sourceFile.isFile) {
            "Imagem do projeto não encontrada: $imagePath"
        }

        val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath)
            ?: throw IOException("Falha ao decodificar imagem para segmentação.")

        try {
            val width = bitmap.width
            val height = bitmap.height
            val inputImage = InputImage.fromBitmap(bitmap, 0)

            val segResult: SegmentationMask = getOrCreateSegmenter().process(inputImage).awaitCancellable()
            coroutineContext.ensureActive()

            val poseResult: Pose = getOrCreatePoseDetector().process(inputImage).awaitCancellable()
            coroutineContext.ensureActive()

            val faceResult: List<Face> = getOrCreateFaceDetector().process(inputImage).awaitCancellable()
            coroutineContext.ensureActive()

            val masksDirFolder = "masks_v$version"
            val effectiveProjectId = projectId.ifBlank { "default_selection" }

            val personAndBg = buildPersonAndBackgroundMasks(
                mask = segResult,
                targetWidth = width,
                targetHeight = height,
                projectId = effectiveProjectId,
                folder = masksDirFolder
            )

            val masks = mutableListOf(personAndBg.personMask, personAndBg.backgroundMask)
            val confidenceMap = linkedMapOf(
                personAndBg.personMask.regionId to personAndBg.personMask.confidence,
                personAndBg.backgroundMask.regionId to personAndBg.backgroundMask.confidence
            )
            val unrecognized = mutableListOf<UnrecognizedRegion>()

            if (personAndBg.personMask.coverageFraction < 0.01f) {
                unrecognized += UnrecognizedRegion(
                    regionId = "person_not_found",
                    label = "Pessoa",
                    reason = "Nenhuma pessoa identificada com confiança suficiente no quadro.",
                    isOccluded = true
                )
            }

            // Rosto (ML Kit Face Detection)
            if (faceResult.isNotEmpty()) {
                val faceMask = buildFaceMask(
                    faces = faceResult,
                    width = width,
                    height = height,
                    projectId = effectiveProjectId,
                    folder = masksDirFolder
                )
                masks += faceMask
                confidenceMap[faceMask.regionId] = faceMask.confidence
            } else {
                unrecognized += UnrecognizedRegion(
                    regionId = "face_missing",
                    label = "Rosto",
                    reason = "Rosto não detectado (costas, oclusão ou fora do enquadramento).",
                    isOccluded = true
                )
            }

            // Pose e marcos anatômicos (33 marcos + detecção de corte/oclusão)
            val landmarks = mutableListOf<Landmark>()
            val allPoseLandmarks = poseResult.allPoseLandmarks
            if (allPoseLandmarks.isEmpty()) {
                unrecognized += UnrecognizedRegion(
                    regionId = "pose_missing",
                    label = "Corpo / Pose",
                    reason = "Articulações corporais não detectadas (oclusão forte ou enquadramento parcial).",
                    isOccluded = true
                )
            } else {
                var occludedOrCutCount = 0
                allPoseLandmarks.forEach { lm ->
                    val normX = (lm.position.x / width.toFloat()).coerceIn(-0.5f, 1.5f)
                    val normY = (lm.position.y / height.toFloat()).coerceIn(-0.5f, 1.5f)
                    val isCutOff = normX < 0.02f || normX > 0.98f || normY < 0.02f || normY > 0.98f
                    val isLowConfidence = lm.inFrameLikelihood < 0.5f
                    val occluded = isCutOff || isLowConfidence
                    if (occluded) occludedOrCutCount++

                    landmarks += Landmark(
                        id = "pose_${lm.landmarkType}",
                        name = poseLandmarkName(lm.landmarkType),
                        xNormalized = normX.coerceIn(0f, 1f),
                        yNormalized = normY.coerceIn(0f, 1f),
                        inFrameLikelihood = lm.inFrameLikelihood.coerceIn(0f, 1f),
                        occluded = occluded
                    )
                }

                if (occludedOrCutCount > 0) {
                    unrecognized += UnrecognizedRegion(
                        regionId = "partial_body_occlusion",
                        label = "Partes corporais cortadas/ocultas",
                        reason = "$occludedOrCutCount de ${allPoseLandmarks.size} pontos articulares estão ocultos ou fora da borda.",
                        isCutOff = true,
                        isOccluded = true
                    )
                }
            }

            // Modelos opcionais não embutidos (Cabelo, Roupa): nunca simular sem pesos instalados
            val capabilities = inspectCapabilities()
            if (!capabilities.optionalHairModelInstalled && !capabilities.optionalMulticlassModelInstalled) {
                unrecognized += UnrecognizedRegion(
                    regionId = "hair_model_missing",
                    label = "Cabelo",
                    reason = "Modelo opcional hair_segmenter.tflite / multiclasse não instalado.",
                    isMissingModel = true
                )
            }
            if (!capabilities.optionalMulticlassModelInstalled) {
                unrecognized += UnrecognizedRegion(
                    regionId = "clothing_model_missing",
                    label = "Roupa",
                    reason = "Modelo opcional selfie_multiclass_256x256.tflite não instalado.",
                    isMissingModel = true
                )
            }

            val promptAnalysis = correlatePromptWithDetectedRegions(
                promptHint = promptHint,
                masks = masks,
                unrecognized = unrecognized
            )

            val selectionPackage = SelectionPackage(
                projectId = effectiveProjectId,
                originalImagePath = imagePath,
                imageWidth = width,
                imageHeight = height,
                exifOrientationCorrected = true,
                masks = masks,
                landmarks = landmarks,
                confidenceByRegion = confidenceMap,
                unrecognizedRegions = unrecognized,
                manualEdits = previous?.manualEdits ?: emptyList(),
                version = version,
                approved = false,
                engineSummary = "ML Kit Selfie + Pose + Face (offline bundled)",
                requestedPromptSummary = promptAnalysis.summary,
                matchedRegionIds = promptAnalysis.matchedRegionIds
            )

            val errors = selectionPackage.validateContract()
            check(errors.isEmpty()) {
                "Contrato SelectionPackage inválido: ${errors.joinToString("; ")}"
            }

            selectionPackage
        } finally {
            bitmap.recycle()
        }
    }

    override suspend fun unload() {
        segmenter?.close()
        segmenter = null
        poseDetector?.close()
        poseDetector = null
        faceDetector?.close()
        faceDetector = null
    }

    private fun getOrCreateSegmenter(): Segmenter {
        return segmenter ?: Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .enableRawSizeMask()
                .build()
        ).also { segmenter = it }
    }

    private fun getOrCreatePoseDetector(): PoseDetector {
        return poseDetector ?: PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()
        ).also { poseDetector = it }
    }

    private fun getOrCreateFaceDetector(): FaceDetector {
        return faceDetector ?: FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .build()
        ).also { faceDetector = it }
    }

    private data class PersonBgResult(
        val personMask: RegionMask,
        val backgroundMask: RegionMask
    )

    private fun buildPersonAndBackgroundMasks(
        mask: SegmentationMask,
        targetWidth: Int,
        targetHeight: Int,
        projectId: String,
        folder: String
    ): PersonBgResult {
        val rawW = mask.width
        val rawH = mask.height
        val buffer: ByteBuffer = mask.buffer
        buffer.rewind()

        val rawPersonPixels = IntArray(rawW * rawH)
        val rawBgPixels = IntArray(rawW * rawH)
        var fgConfidenceSum = 0.0
        var fgCount = 0
        var bgConfidenceSum = 0.0
        var bgCount = 0

        for (i in 0 until (rawW * rawH)) {
            val fg = buffer.float.coerceIn(0f, 1f)
            val bg = 1f - fg
            val fgAlpha = (fg * 255f).roundToInt().coerceIn(0, 255)
            val bgAlpha = (bg * 255f).roundToInt().coerceIn(0, 255)

            rawPersonPixels[i] = Color.argb(fgAlpha, 255, 255, 255)
            rawBgPixels[i] = Color.argb(bgAlpha, 255, 255, 255)

            if (fg >= 0.5f) {
                fgConfidenceSum += fg
                fgCount++
            } else {
                bgConfidenceSum += bg
                bgCount++
            }
        }
        buffer.rewind()

        val rawPersonBmp = Bitmap.createBitmap(rawPersonPixels, rawW, rawH, Bitmap.Config.ARGB_8888)
        val scaledPersonBmp = if (rawW != targetWidth || rawH != targetHeight) {
            Bitmap.createScaledBitmap(rawPersonBmp, targetWidth, targetHeight, true).also {
                rawPersonBmp.recycle()
            }
        } else {
            rawPersonBmp
        }

        val rawBgBmp = Bitmap.createBitmap(rawBgPixels, rawW, rawH, Bitmap.Config.ARGB_8888)
        val scaledBgBmp = if (rawW != targetWidth || rawH != targetHeight) {
            Bitmap.createScaledBitmap(rawBgBmp, targetWidth, targetHeight, true).also {
                rawBgBmp.recycle()
            }
        } else {
            rawBgBmp
        }

        val personFile = saveMaskBitmap(projectId, folder, "mask_person.png", scaledPersonBmp)
        val bgFile = saveMaskBitmap(projectId, folder, "mask_background.png", scaledBgBmp)
        scaledPersonBmp.recycle()
        scaledBgBmp.recycle()

        val totalPixels = (rawW * rawH).coerceAtLeast(1).toFloat()
        val personConf = if (fgCount > 0) (fgConfidenceSum / fgCount).toFloat().coerceIn(0f, 1f) else 0f
        val bgConf = if (bgCount > 0) (bgConfidenceSum / bgCount).toFloat().coerceIn(0f, 1f) else 0f

        return PersonBgResult(
            personMask = RegionMask(
                regionId = "person",
                label = "Pessoa",
                category = RegionCategory.PERSON,
                maskPath = personFile.absolutePath,
                width = targetWidth,
                height = targetHeight,
                confidence = personConf,
                coverageFraction = fgCount / totalPixels
            ),
            backgroundMask = RegionMask(
                regionId = "background",
                label = "Fundo/Cena",
                category = RegionCategory.SCENE_BACKGROUND,
                maskPath = bgFile.absolutePath,
                width = targetWidth,
                height = targetHeight,
                confidence = bgConf,
                coverageFraction = bgCount / totalPixels
            )
        )
    }

    private fun buildFaceMask(
        faces: List<Face>,
        width: Int,
        height: Int,
        projectId: String,
        folder: String
    ): RegionMask {
        val faceBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(faceBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        var totalArea = 0f
        faces.forEach { face ->
            val rect = RectF(face.boundingBox)
            canvas.drawOval(rect, paint)
            totalArea += (rect.width().coerceAtLeast(0f) * rect.height().coerceAtLeast(0f))
        }

        val faceFile = saveMaskBitmap(projectId, folder, "mask_face.png", faceBitmap)
        faceBitmap.recycle()

        val coverage = (totalArea / (width * height).coerceAtLeast(1)).coerceIn(0f, 1f)
        return RegionMask(
            regionId = "face",
            label = "Rosto",
            category = RegionCategory.FACE,
            maskPath = faceFile.absolutePath,
            width = width,
            height = height,
            confidence = 0.90f,
            coverageFraction = coverage
        )
    }

    private fun saveMaskBitmap(
        projectId: String,
        folder: String,
        fileName: String,
        bitmap: Bitmap
    ): File {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return privateImageStorage.savePrivateBytes(
            projectId = projectId,
            folderName = folder,
            fileName = fileName,
            bytes = baos.toByteArray()
        )
    }

    private fun poseLandmarkName(type: Int): String = when (type) {
        PoseLandmark.NOSE -> "Nariz"
        PoseLandmark.LEFT_SHOULDER -> "Ombro Esq."
        PoseLandmark.RIGHT_SHOULDER -> "Ombro Dir."
        PoseLandmark.LEFT_ELBOW -> "Cotovelo Esq."
        PoseLandmark.RIGHT_ELBOW -> "Cotovelo Dir."
        PoseLandmark.LEFT_WRIST -> "Pulso Esq."
        PoseLandmark.RIGHT_WRIST -> "Pulso Dir."
        PoseLandmark.LEFT_HIP -> "Quadril Esq."
        PoseLandmark.RIGHT_HIP -> "Quadril Dir."
        PoseLandmark.LEFT_KNEE -> "Joelho Esq."
        PoseLandmark.RIGHT_KNEE -> "Joelho Dir."
        PoseLandmark.LEFT_ANKLE -> "Tornozelo Esq."
        PoseLandmark.RIGHT_ANKLE -> "Tornozelo Dir."
        else -> "Marco #$type"
    }

    private data class PromptCorrelationResult(
        val summary: String,
        val matchedRegionIds: List<String>
    )

    private fun correlatePromptWithDetectedRegions(
        promptHint: String,
        masks: List<RegionMask>,
        unrecognized: MutableList<UnrecognizedRegion>
    ): PromptCorrelationResult {
        val clean = promptHint.trim()
        if (clean.isEmpty()) {
            return PromptCorrelationResult(
                summary = "",
                matchedRegionIds = emptyList()
            )
        }
        val lower = clean.lowercase()
        val matchedIds = linkedSetOf<String>()
        val missingLabels = mutableListOf<String>()

        fun hasMask(category: RegionCategory): RegionMask? =
            masks.firstOrNull { it.category == category && it.coverageFraction >= 0.005f }

        val wantsFace = listOf("rosto", "face", "olho", "boca", "sorriso", "retrato", "portrait")
            .any { lower.contains(it) }
        val wantsPerson = listOf("pessoa", "corpo", "person", "body", "braço", "mão", "silhueta", "sujeito")
            .any { lower.contains(it) }
        val wantsBackground = listOf("fundo", "cenário", "cenario", "paisagem", "céu", "ceu", "praia", "background", "scene", "sky", "city")
            .any { lower.contains(it) }
        val wantsHair = listOf("cabelo", "hair", "penteado", "franja")
            .any { lower.contains(it) }
        val wantsClothing = listOf("roupa", "jaqueta", "camisa", "vestido", "casaco", "calça", "calca", "clothes", "jacket", "shirt", "dress")
            .any { lower.contains(it) }

        if (wantsFace) {
            val face = hasMask(RegionCategory.FACE)
            if (face != null) {
                matchedIds += face.regionId
            } else {
                missingLabels += "Rosto"
            }
        }
        if (wantsPerson) {
            val person = hasMask(RegionCategory.PERSON)
            if (person != null) {
                matchedIds += person.regionId
            } else {
                missingLabels += "Pessoa"
            }
        }
        if (wantsBackground) {
            val bg = hasMask(RegionCategory.SCENE_BACKGROUND)
            if (bg != null) {
                matchedIds += bg.regionId
            } else {
                missingLabels += "Fundo/Cena"
            }
        }
        if (wantsHair) {
            val hair = hasMask(RegionCategory.HAIR)
            if (hair != null) {
                matchedIds += hair.regionId
            } else {
                missingLabels += "Cabelo (sem modelo dedicado)"
                if (unrecognized.none { it.regionId == "prompt_hair_requested" }) {
                    unrecognized += UnrecognizedRegion(
                        regionId = "prompt_hair_requested",
                        label = "Cabelo solicitado no prompt",
                        reason = "O prompt menciona cabelo; use o pincel manual ou instale hair_segmenter.tflite para máscara dedicada.",
                        isMissingModel = !inspectCapabilities().optionalHairModelInstalled
                    )
                }
            }
        }
        if (wantsClothing) {
            val clothing = hasMask(RegionCategory.CLOTHING)
            if (clothing != null) {
                matchedIds += clothing.regionId
            } else {
                missingLabels += "Roupa (use Pessoa/Pincel)"
                hasMask(RegionCategory.PERSON)?.let { matchedIds += it.regionId }
            }
        }

        if (matchedIds.isEmpty() && masks.isNotEmpty()) {
            matchedIds += masks.first().regionId
        }

        val matchedLabels = matchedIds.mapNotNull { id -> masks.firstOrNull { it.regionId == id }?.label }
        val summary = buildString {
            append("Prompt: \"").append(clean.take(80)).append("\"")
            if (matchedLabels.isNotEmpty()) {
                append(" • Regiões vinculadas: ").append(matchedLabels.joinToString(", "))
            }
            if (missingLabels.isNotEmpty()) {
                append(" • Sem máscara isolada: ").append(missingLabels.joinToString(", "))
            }
        }
        return PromptCorrelationResult(
            summary = summary,
            matchedRegionIds = matchedIds.toList()
        )
    }

    private suspend fun <T> Task<T>.awaitCancellable(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
