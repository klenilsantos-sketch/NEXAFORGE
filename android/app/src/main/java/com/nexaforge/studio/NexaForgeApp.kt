package com.nexaforge.studio

import android.app.Application
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.engine.generation.InpaintBlendUtils
import com.nexaforge.studio.engine.generation.MnnGenerationAdapter
import com.nexaforge.studio.engine.generation.MnnModelDownloader
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.engine.segmentation.LocalEdgeMattingRefiner
import com.nexaforge.studio.engine.segmentation.MlKitSegmentationEngine

class NexaForgeApp : Application() {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    var nativeStatusMessage: String = "Não inicializado"
        private set

    val privateImageStorage: PrivateImageStorage by lazy { PrivateImageStorage(this) }

    val mlKitSegmentationEngine: MlKitSegmentationEngine by lazy {
        MlKitSegmentationEngine(
            context = this,
            privateImageStorage = privateImageStorage
        )
    }

    val localEdgeMattingRefiner: LocalEdgeMattingRefiner by lazy {
        LocalEdgeMattingRefiner(
            context = this,
            privateImageStorage = privateImageStorage
        )
    }

    val mnnModelStore: MnnModelStore by lazy { MnnModelStore(context = this) }

    val mnnModelDownloader: MnnModelDownloader by lazy {
        MnnModelDownloader(context = this, modelStore = mnnModelStore)
    }

    val mnnGenerationAdapter: MnnGenerationAdapter by lazy {
        MnnGenerationAdapter(
            context = this,
            modelStore = mnnModelStore,
            privateImageStorage = privateImageStorage
        )
    }

    external fun nativeAbiInfo(): String
    external fun nativeParseWeightedPrompt(prompt: String): String
    external fun nativeComputeChamferDistance(maskPixels: IntArray, width: Int, height: Int): IntArray?
    external fun nativeSdCoreAbiInfo(): String

    override fun onCreate() {
        super.onCreate()
        AppDiagnosticsCenter.init(this)
        AppDiagnosticsCenter.installUncaughtExceptionHandler()
        loadNativeBridge()
    }

    private fun loadNativeBridge() {
        runCatching { System.loadLibrary("c++_shared") }

        var jniLoaded = false
        var abi = "desconhecida"
        try {
            System.loadLibrary("nexaforge_native")
            abi = nativeAbiInfo()
            InpaintBlendUtils.nativeChamferDistanceProvider = { pixels, width, height ->
                nativeComputeChamferDistance(pixels, width, height)
            }
            jniLoaded = true
        } catch (error: UnsatisfiedLinkError) {
            InpaintBlendUtils.nativeChamferDistanceProvider = null
            isNativeLoaded = false
            nativeStatusMessage = "Biblioteca nativa ausente: ${error.message ?: "UnsatisfiedLinkError"}"
            AppDiagnosticsCenter.reportError(
                title = "Falha ao carregar biblioteca C++/JNI nativa",
                whereHappened = "NexaForgeApp.loadNativeBridge",
                moment = "Application.onCreate",
                whatCaused = "UnsatisfiedLinkError: ${error.message ?: "libnexaforge_native.so ausente"}",
                triggeringCall = "System.loadLibrary(\"nexaforge_native\")",
                throwable = error
            )
            return
        }

        try {
            System.loadLibrary("stable_diffusion_core")
            val sdCoreAbi = nativeSdCoreAbiInfo()
            isNativeLoaded = jniLoaded
            nativeStatusMessage = "Bibliotecas nativas carregadas ($abi • $sdCoreAbi)"
        } catch (error: UnsatisfiedLinkError) {
            isNativeLoaded = false
            nativeStatusMessage = "Motor nativo libstable_diffusion_core.so ausente: ${error.message ?: "UnsatisfiedLinkError"}"
            AppDiagnosticsCenter.reportError(
                title = "Falha ao carregar biblioteca nativa Stable Diffusion",
                whereHappened = "NexaForgeApp.loadNativeBridge",
                moment = "Application.onCreate",
                whatCaused = "UnsatisfiedLinkError: ${error.message ?: "libstable_diffusion_core.so ausente"}",
                triggeringCall = "System.loadLibrary(\"stable_diffusion_core\")",
                throwable = error
            )
        }
    }
}
