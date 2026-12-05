package com.nexaforge.studio.domain.model

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class RegionCategory(val displayName: String) {
    PERSON("Pessoa"),
    FACE("Rosto"),
    HAIR("Cabelo"),
    CLOTHING("Roupa"),
    BODY_PART("Corpo/Partes"),
    SCENE_BACKGROUND("Fundo/Cena"),
    OBJECT("Objeto")
}

data class RegionMask(
    val regionId: String,
    val label: String,
    val category: RegionCategory,
    val maskPath: String,
    val width: Int,
    val height: Int,
    val confidence: Float,
    val coverageFraction: Float,
    val editable: Boolean = true,
    val locked: Boolean = false
)

data class Landmark(
    val id: String,
    val name: String,
    val xNormalized: Float,
    val yNormalized: Float,
    val inFrameLikelihood: Float,
    val occluded: Boolean
)

data class UnrecognizedRegion(
    val regionId: String,
    val label: String,
    val reason: String,
    val isCutOff: Boolean = false,
    val isOccluded: Boolean = false,
    val isMissingModel: Boolean = false
)

enum class MaskEditOperation {
    BRUSH_ADD,
    ERASE_SUBTRACT,
    LOCK_REGION,
    UNLOCK_REGION,
    INVERT,
    SMOOTH,
    EXPAND,
    CONTRACT
}

data class MaskEdit(
    val editId: String,
    val regionId: String,
    val operation: MaskEditOperation,
    val radiusPx: Float = 0f,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class SelectionPackage(
    val projectId: String,
    val originalImagePath: String,
    val imageWidth: Int,
    val imageHeight: Int,
    val exifOrientationCorrected: Boolean,
    val masks: List<RegionMask>,
    val landmarks: List<Landmark>,
    val confidenceByRegion: Map<String, Float>,
    val unrecognizedRegions: List<UnrecognizedRegion>,
    val manualEdits: List<MaskEdit>,
    val version: Int,
    val approved: Boolean,
    val engineSummary: String,
    val requestedPromptSummary: String = "",
    val matchedRegionIds: List<String> = emptyList(),
    val approvedAtMillis: Long = 0L,
    val approvalSealSha256: String = ""
) {
    fun validateContract(): List<String> {
        val errors = mutableListOf<String>()
        if (projectId.isBlank()) errors += "projectId vazio"
        if (originalImagePath.isBlank()) errors += "originalImagePath vazio"
        if (imageWidth <= 0 || imageHeight <= 0) errors += "Dimensões originais inválidas (${imageWidth}x${imageHeight})"
        if (version < 1) errors += "Versão de seleção inválida ($version)"
        masks.forEach { mask ->
            if (mask.width != imageWidth || mask.height != imageHeight) {
                errors += "Máscara '${mask.regionId}' (${mask.width}x${mask.height}) desalinhada da imagem (${imageWidth}x${imageHeight})"
            }
            if (mask.confidence !in 0f..1f) {
                errors += "Confiança inválida em '${mask.regionId}': ${mask.confidence}"
            }
        }
        return errors
    }

    /**
     * Calcula selo SHA-256 determinístico vinculando projeto, dimensões, versão, estado
     * das regiões (locked/editable) e, quando solicitado, os bytes reais dos arquivos PNG.
     */
    fun computeApprovalSeal(includeDiskFileHashes: Boolean = true): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val header = listOf(
            projectId,
            originalImagePath,
            imageWidth.toString(),
            imageHeight.toString(),
            version.toString()
        ).joinToString("|")
        digest.update(header.toByteArray(Charsets.UTF_8))

        masks.sortedBy { it.regionId }.forEach { mask ->
            val meta = listOf(
                mask.regionId,
                mask.label,
                mask.category.name,
                mask.maskPath,
                mask.editable.toString(),
                mask.locked.toString(),
                String.format(java.util.Locale.US, "%.5f", mask.coverageFraction)
            ).joinToString("|")
            digest.update(meta.toByteArray(Charsets.UTF_8))
            if (includeDiskFileHashes) {
                val file = File(mask.maskPath)
                if (file.isFile && file.length() > 0L) {
                    digest.update(file.readBytes())
                } else {
                    digest.update("MISSING_FILE".toByteArray(Charsets.UTF_8))
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun withSafeApproval(
        nowMillis: Long = System.currentTimeMillis(),
        includeDiskFileHashes: Boolean = true
    ): SelectionPackage {
        val seal = computeApprovalSeal(includeDiskFileHashes = includeDiskFileHashes)
        return copy(
            approved = true,
            approvedAtMillis = nowMillis,
            approvalSealSha256 = seal
        )
    }

    /**
     * Verifica se o pacote possui aprovação explícita válida e íntegra.
     * Detecta adulteração de versão, alteração em região travada/editável ou modificação de PNG em disco.
     */
    fun verifySafeApproval(requireFilesOnDisk: Boolean = true): List<String> {
        val errors = validateContract().toMutableList()
        if (!approved) {
            errors += "Seleção ainda não foi aprovada manualmente pelo usuário"
            return errors
        }
        if (approvalSealSha256.isBlank()) {
            errors += "Selo criptográfico SHA-256 de aprovação ausente"
            return errors
        }
        if (requireFilesOnDisk) {
            masks.forEach { mask ->
                val f = File(mask.maskPath)
                if (!f.exists() || !f.isFile || f.length() <= 0L) {
                    errors += "Arquivo da máscara '${mask.label}' ausente em disco: ${mask.maskPath}"
                }
            }
        }
        if (errors.isEmpty()) {
            val expected = computeApprovalSeal(includeDiskFileHashes = requireFilesOnDisk)
            if (expected != approvalSealSha256) {
                errors += "Selo de aprovação SHA-256 inválido ou máscara modificada após aprovação"
            }
        }
        return errors
    }

    fun toJsonString(): String {
        val root = JSONObject()
        root.put("projectId", projectId)
        root.put("originalImagePath", originalImagePath)
        root.put("imageWidth", imageWidth)
        root.put("imageHeight", imageHeight)
        root.put("exifOrientationCorrected", exifOrientationCorrected)
        root.put("version", version)
        root.put("approved", approved)
        root.put("approvedAtMillis", approvedAtMillis)
        root.put("approvalSealSha256", approvalSealSha256)
        root.put("engineSummary", engineSummary)
        root.put("requestedPromptSummary", requestedPromptSummary)
        val matchedArr = JSONArray()
        matchedRegionIds.forEach { matchedArr.put(it) }
        root.put("matchedRegionIds", matchedArr)

        val masksArr = JSONArray()
        masks.forEach { m ->
            masksArr.put(
                JSONObject().apply {
                    put("regionId", m.regionId)
                    put("label", m.label)
                    put("category", m.category.name)
                    put("maskPath", m.maskPath)
                    put("width", m.width)
                    put("height", m.height)
                    put("confidence", m.confidence.toDouble())
                    put("coverageFraction", m.coverageFraction.toDouble())
                    put("editable", m.editable)
                    put("locked", m.locked)
                }
            )
        }
        root.put("masks", masksArr)

        val landmarksArr = JSONArray()
        landmarks.forEach { l ->
            landmarksArr.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("name", l.name)
                    put("xNormalized", l.xNormalized.toDouble())
                    put("yNormalized", l.yNormalized.toDouble())
                    put("inFrameLikelihood", l.inFrameLikelihood.toDouble())
                    put("occluded", l.occluded)
                }
            )
        }
        root.put("landmarks", landmarksArr)

        val confObj = JSONObject()
        confidenceByRegion.forEach { (k, v) -> confObj.put(k, v.toDouble()) }
        root.put("confidenceByRegion", confObj)

        val unrecArr = JSONArray()
        unrecognizedRegions.forEach { u ->
            unrecArr.put(
                JSONObject().apply {
                    put("regionId", u.regionId)
                    put("label", u.label)
                    put("reason", u.reason)
                    put("isCutOff", u.isCutOff)
                    put("isOccluded", u.isOccluded)
                    put("isMissingModel", u.isMissingModel)
                }
            )
        }
        root.put("unrecognizedRegions", unrecArr)

        val editsArr = JSONArray()
        manualEdits.forEach { e ->
            editsArr.put(
                JSONObject().apply {
                    put("editId", e.editId)
                    put("regionId", e.regionId)
                    put("operation", e.operation.name)
                    put("radiusPx", e.radiusPx.toDouble())
                    put("timestampMillis", e.timestampMillis)
                }
            )
        }
        root.put("manualEdits", editsArr)

        return root.toString()
    }

    companion object {
        fun fromJsonString(json: String): SelectionPackage {
            val root = JSONObject(json)
            val masksArr = root.optJSONArray("masks") ?: JSONArray()
            val masks = buildList {
                for (i in 0 until masksArr.length()) {
                    val o = masksArr.getJSONObject(i)
                    add(
                        RegionMask(
                            regionId = o.getString("regionId"),
                            label = o.getString("label"),
                            category = o.getString("category").let { raw ->
                                val norm = raw.replace("_", "").lowercase()
                                RegionCategory.entries.firstOrNull {
                                    it.name.replace("_", "").lowercase() == norm
                                } ?: RegionCategory.OBJECT
                            },
                            maskPath = o.getString("maskPath"),
                            width = o.getInt("width"),
                            height = o.getInt("height"),
                            confidence = o.getDouble("confidence").toFloat(),
                            coverageFraction = o.optDouble("coverageFraction", 0.0).toFloat(),
                            editable = o.optBoolean("editable", true),
                            locked = o.optBoolean("locked", false)
                        )
                    )
                }
            }

            val landmarksArr = root.optJSONArray("landmarks") ?: JSONArray()
            val landmarks = buildList {
                for (i in 0 until landmarksArr.length()) {
                    val o = landmarksArr.getJSONObject(i)
                    add(
                        Landmark(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            xNormalized = o.getDouble("xNormalized").toFloat(),
                            yNormalized = o.getDouble("yNormalized").toFloat(),
                            inFrameLikelihood = o.getDouble("inFrameLikelihood").toFloat(),
                            occluded = o.optBoolean("occluded", false)
                        )
                    )
                }
            }

            val confObj = root.optJSONObject("confidenceByRegion") ?: JSONObject()
            val confMap = buildMap {
                confObj.keys().forEach { key ->
                    put(key, confObj.getDouble(key).toFloat())
                }
            }

            val unrecArr = root.optJSONArray("unrecognizedRegions") ?: JSONArray()
            val unrecList = buildList {
                for (i in 0 until unrecArr.length()) {
                    val o = unrecArr.getJSONObject(i)
                    add(
                        UnrecognizedRegion(
                            regionId = o.getString("regionId"),
                            label = o.getString("label"),
                            reason = o.getString("reason"),
                            isCutOff = o.optBoolean("isCutOff", false),
                            isOccluded = o.optBoolean("isOccluded", false),
                            isMissingModel = o.optBoolean("isMissingModel", false)
                        )
                    )
                }
            }

            val editsArr = root.optJSONArray("manualEdits") ?: JSONArray()
            val editsList = buildList {
                for (i in 0 until editsArr.length()) {
                    val o = editsArr.getJSONObject(i)
                    add(
                        MaskEdit(
                            editId = o.getString("editId"),
                            regionId = o.getString("regionId"),
                            operation = o.getString("operation").let { raw ->
                                val norm = raw.replace("_", "").lowercase()
                                MaskEditOperation.entries.firstOrNull {
                                    it.name.replace("_", "").lowercase() == norm
                                } ?: MaskEditOperation.BRUSH_ADD
                            },
                            radiusPx = o.optDouble("radiusPx", 0.0).toFloat(),
                            timestampMillis = o.optLong("timestampMillis", 0L)
                        )
                    )
                }
            }

            val matchedArr = root.optJSONArray("matchedRegionIds") ?: JSONArray()
            val matchedList = buildList {
                for (i in 0 until matchedArr.length()) {
                    add(matchedArr.getString(i))
                }
            }

            return SelectionPackage(
                projectId = root.getString("projectId"),
                originalImagePath = root.getString("originalImagePath"),
                imageWidth = root.getInt("imageWidth"),
                imageHeight = root.getInt("imageHeight"),
                exifOrientationCorrected = root.optBoolean("exifOrientationCorrected", true),
                masks = masks,
                landmarks = landmarks,
                confidenceByRegion = confMap,
                unrecognizedRegions = unrecList,
                manualEdits = editsList,
                version = root.getInt("version"),
                approved = root.getBoolean("approved"),
                engineSummary = root.optString("engineSummary", ""),
                requestedPromptSummary = root.optString("requestedPromptSummary", ""),
                matchedRegionIds = matchedList,
                approvedAtMillis = root.optLong("approvedAtMillis", 0L),
                approvalSealSha256 = root.optString("approvalSealSha256", "")
            )
        }
    }
}
