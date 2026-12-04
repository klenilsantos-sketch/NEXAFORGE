package com.nexaforge.studio.engine.segmentation

import com.nexaforge.studio.domain.model.SelectionPackage

data class RegionRefinementDiff(
    val regionId: String,
    val label: String,
    val skippedBecauseLocked: Boolean,
    val coverageBefore: Float,
    val coverageAfter: Float,
    val changedPixelsPercent: Float,
    val holesClosedCount: Int,
    val note: String,
    val lockedBleedPreventedPixels: Int = 0
)

data class MaskRefinementReport(
    val beforePackage: SelectionPackage,
    val afterPackage: SelectionPackage,
    val engineUsed: String,
    val externalOnnxInstalled: Boolean,
    val regionDiffs: List<RegionRefinementDiff>,
    val logs: List<String>
)

/**
 * Contrato isolado da IA 2: refina exclusivamente máscaras e bordas.
 * É proibido depender ou acionar qualquer motor de geração de imagens a partir deste contrato.
 */
interface MaskRefinementEngine {
    fun isExternalRefinerModelInstalled(): Boolean

    suspend fun refine(
        selectionPackage: SelectionPackage,
        options: MaskRefinementOptions = MaskRefinementOptions()
    ): MaskRefinementReport

    suspend fun unload()
}
