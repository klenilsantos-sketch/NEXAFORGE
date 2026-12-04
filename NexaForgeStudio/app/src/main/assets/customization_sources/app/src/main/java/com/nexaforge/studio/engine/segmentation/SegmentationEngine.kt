package com.nexaforge.studio.engine.segmentation

import com.nexaforge.studio.domain.model.SelectionPackage

data class SegmentationCapabilityReport(
    val bundledPersonSegmentationAvailable: Boolean,
    val bundledPoseDetectionAvailable: Boolean,
    val bundledFaceDetectionAvailable: Boolean,
    val optionalMulticlassModelInstalled: Boolean,
    val optionalHairModelInstalled: Boolean,
    val optionalRefinerModelInstalled: Boolean
)

interface SegmentationEngine {
    fun inspectCapabilities(): SegmentationCapabilityReport

    suspend fun analyze(
        imagePath: String,
        projectId: String = "",
        version: Int = 1,
        previous: SelectionPackage? = null,
        promptHint: String = ""
    ): SelectionPackage

    suspend fun unload()
}
