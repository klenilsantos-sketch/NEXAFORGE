plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val isTermuxEnv = System.getenv("PREFIX")?.contains("com.termux") == true ||
    file("/data/data/com.termux/files/usr/bin/aapt2").exists()
val usePrebuiltNative = providers.gradleProperty("nexaforgeUsePrebuiltNative")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(isTermuxEnv)
val configuredNdkVersion = providers.gradleProperty("nexaforgeNdkVersion")
    .orElse("27.0.12077973")
    .get()
val configuredCmakeVersion = providers.gradleProperty("nexaforgeCmakeVersion")
    .orElse("3.22.1")
    .get()
val prebuiltJniLibsDir = providers.gradleProperty("nexaforgePrebuiltJniLibsDir")
    .map { file(it) }
    .orElse(layout.buildDirectory.dir("termux-jniLibs").map { it.asFile })

android {
    namespace = "com.nexaforge.studio"
    compileSdk = 35
    if (!usePrebuiltNative) {
        ndkVersion = configuredNdkVersion
    }

    defaultConfig {
        applicationId = "com.nexaforge.studio"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.3.0-stage3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        if (!usePrebuiltNative) {
            externalNativeBuild {
                cmake {
                    cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                    arguments += listOf(
                        "-DNEXAFORGE_REQUIRE_SD_CORE=ON",
                        "-DANDROID_STL=c++_static",
                        "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                    )
                }
            }
        }
    }

    val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
        ?: System.getenv("NEXAFORGE_KEYSTORE_PATH")
        ?: providers.gradleProperty("ANDROID_KEYSTORE_PATH").orNull
        ?: providers.gradleProperty("NEXAFORGE_KEYSTORE_PATH").orNull
    val hasReleaseKeystore = !releaseKeystorePath.isNullOrBlank() && file(releaseKeystorePath).isFile

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                    ?: System.getenv("NEXAFORGE_KEYSTORE_PASSWORD")
                    ?: providers.gradleProperty("ANDROID_KEYSTORE_PASSWORD").orNull
                    ?: providers.gradleProperty("NEXAFORGE_KEYSTORE_PASSWORD").orNull
                    ?: ""
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                    ?: System.getenv("NEXAFORGE_KEY_ALIAS")
                    ?: providers.gradleProperty("ANDROID_KEY_ALIAS").orNull
                    ?: providers.gradleProperty("NEXAFORGE_KEY_ALIAS").orNull
                    ?: ""
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
                    ?: System.getenv("NEXAFORGE_KEY_PASSWORD")
                    ?: providers.gradleProperty("ANDROID_KEY_PASSWORD").orNull
                    ?: providers.gradleProperty("NEXAFORGE_KEY_PASSWORD").orNull
                    ?: ""
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
        release {
            // Usa keystore de produção quando configurado via GitHub Secrets ou Gradle properties;
            // caso contrário usa assinatura debug para manter o APK instalável.
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    if (usePrebuiltNative) {
        sourceSets.getByName("main").jniLibs.srcDir(prebuiltJniLibsDir.get())
    } else {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = configuredCmakeVersion
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("mnn", "weight", "mtok", "json", "bin", "tflite", "onnx")
    }

    packaging {
        jniLibs {
            // Extrai libMNN.so, libnexaforge_native.so e libstable_diffusion_core.so
            // em nativeLibraryDir na instalação do APK para carregamento e inspeção.
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.mlkit.segmentation.selfie)
    implementation(libs.mlkit.pose.detection)
    implementation(libs.mlkit.face.detection)
    implementation(libs.onnxruntime.android)
    implementation(libs.tensorflow.lite)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

val syncCustomizationSourcesAsset by tasks.registering {
    val repoRoot = rootProject.projectDir
    val assetsOutDir = file("src/main/assets/customization_sources")
    val pathsToSync = listOf(
        "app/src/main/java/com/nexaforge/studio/engine/restrictions/GenerationRestrictionsEngine.kt",
        "app/src/main/java/com/nexaforge/studio/engine/restrictions/MaskRestrictionsEngine.kt",
        "app/src/main/java/com/nexaforge/studio/engine/restrictions/AdminRestrictionReports.kt",
        "app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt",
        "app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelStore.kt",
        "app/src/main/java/com/nexaforge/studio/engine/orchestration/EngineResourceManager.kt",
        "app/src/main/java/com/nexaforge/studio/engine/generation/GenerationRequestMapper.kt",
        "app/src/main/java/com/nexaforge/studio/engine/generation/MnnGenerationAdapter.kt",
        "app/src/main/java/com/nexaforge/studio/engine/generation/InpaintBlendUtils.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/MlKitSegmentationEngine.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/SegmentationRepository.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/MaskOperations.kt",
        "app/src/main/java/com/nexaforge/studio/engine/orchestration/Ia2PostGenerationEvaluator.kt",
        "app/src/main/java/com/nexaforge/studio/prompt/PromptWeightEditor.kt",
        "app/src/main/java/com/nexaforge/studio/domain/model/GenerationModels.kt",
        "app/src/main/java/com/nexaforge/studio/engine/orchestration/AiPipelineCoordinator.kt",
        "app/src/main/java/com/nexaforge/studio/domain/usecase/GenerateImageUseCase.kt",
        "app/src/main/java/com/nexaforge/studio/service/ImageBackendService.kt",
        "app/src/main/java/com/nexaforge/studio/feature/home/HomeScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/editor/ImageEditorScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/selection/SelectionScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/refinement/RefinementScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/settings/SettingsScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleSettingsScreen.kt",
        "app/src/main/java/com/nexaforge/studio/ui/components/NexaScreenScaffold.kt",
        "app/src/main/java/com/nexaforge/studio/ui/components/NexaBottomBar.kt",
        "app/src/main/java/com/nexaforge/studio/ui/components/DiagnosticReportDialog.kt",
        "app/src/main/java/com/nexaforge/studio/engine/image_processing/ImageImportAndEditProcessor.kt",
        "app/src/main/java/com/nexaforge/studio/feature/history/HistoryScreen.kt",
        "app/src/main/java/com/nexaforge/studio/data/repository/ProjectRepository.kt",
        "app/src/main/java/com/nexaforge/studio/core/storage/PrivateImageStorage.kt",
        "app/src/main/java/com/nexaforge/studio/feature/editor/ImageEditorViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/domain/usecase/RunSelectionUseCase.kt",
        "app/src/main/java/com/nexaforge/studio/domain/usecase/RefineSelectionUseCase.kt",
        "app/src/main/java/com/nexaforge/studio/customization/PatchRepository.kt",
        "app/src/main/java/com/nexaforge/studio/customization/SourceCatalog.kt",
        "app/src/main/java/com/nexaforge/studio/customization/CodeChangeValidator.kt",
        "app/src/main/java/com/nexaforge/studio/customization/RestrictionsAccessGuard.kt",
        "app/src/main/cpp/nexaforge_jni.cpp",
        "app/src/main/cpp/image_backend/PromptProcessor.hpp",
        "app/src/main/cpp/CMakeLists.txt",
        "app/src/main/java/com/nexaforge/studio/NexaForgeApp.kt",
        "app/src/main/java/com/nexaforge/studio/core/diagnostics/AppDiagnosticsCenter.kt",
        "app/src/main/java/com/nexaforge/studio/data/db/Entities.kt",
        "app/src/main/java/com/nexaforge/studio/data/db/NexaDatabase.kt",
        "app/src/main/java/com/nexaforge/studio/data/db/ProjectDao.kt",
        "app/src/main/java/com/nexaforge/studio/data/preferences/AppPreferencesStore.kt",
        "gradle/libs.versions.toml",
        "app/src/main/res/xml/network_security_config.xml",
        "app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelDownloader.kt",
        "app/src/main/assets/model_manifests/sd15_manifest.json",
        "app/src/main/assets/model_manifests/segmentation_manifest.json",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/LocalEdgeMattingRefiner.kt",
        "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationViewModel.kt",
        "app/src/main/cpp/stable_diffusion_core.cpp",
        "app/src/main/cpp/localdream/Config.hpp",
        "app/src/main/cpp/localdream/DPMSolverMultistepScheduler.hpp",
        "app/src/main/cpp/localdream/EulerAncestralDiscreteScheduler.hpp",
        "app/src/main/cpp/localdream/EulerDiscreteScheduler.hpp",
        "app/src/main/cpp/localdream/FloatConversion.hpp",
        "app/src/main/cpp/localdream/FlowMatchScheduler.hpp",
        "app/src/main/cpp/localdream/LaplacianBlend.hpp",
        "app/src/main/cpp/localdream/LCMScheduler.hpp",
        "app/src/main/cpp/localdream/Logger.hpp",
        "app/src/main/cpp/localdream/LoraMapping.hpp",
        "app/src/main/cpp/localdream/MemUtils.hpp",
        "app/src/main/cpp/localdream/MnnUtils.hpp",
        "app/src/main/cpp/localdream/Pipeline.hpp",
        "app/src/main/cpp/localdream/PipelineAnima.hpp",
        "app/src/main/cpp/localdream/PipelineQnn.hpp",
        "app/src/main/cpp/localdream/PipelineSd15Cpu.hpp",
        "app/src/main/cpp/localdream/PipelineSd15Npu.hpp",
        "app/src/main/cpp/localdream/PipelineSdxl.hpp",
        "app/src/main/cpp/localdream/PromptCache.hpp",
        "app/src/main/cpp/localdream/PromptProcessor.hpp",
        "app/src/main/cpp/localdream/QnnModel.hpp",
        "app/src/main/cpp/localdream/QnnModelStub.hpp",
        "app/src/main/cpp/localdream/QnnRuntime.hpp",
        "app/src/main/cpp/localdream/RequestParser.hpp",
        "app/src/main/cpp/localdream/SDStructure.hpp",
        "app/src/main/cpp/localdream/SDUtils.hpp",
        "app/src/main/cpp/localdream/SafeTensor2MNN.hpp",
        "app/src/main/cpp/localdream/SafeTensorReader.hpp",
        "app/src/main/cpp/localdream/Scheduler.hpp",
        "app/src/main/cpp/localdream/Sha256.hpp",
        "app/src/main/cpp/localdream/TextEncoder.hpp",
        "app/src/main/cpp/localdream/Tiling.hpp",
        "app/src/main/cpp/localdream/Upscaler.hpp",
        "app/src/main/java/com/nexaforge/studio/MainActivity.kt",
        "app/src/main/java/com/nexaforge/studio/navigation/Routes.kt",
        "app/src/main/java/com/nexaforge/studio/navigation/AppNavHost.kt",
        "app/src/main/java/com/nexaforge/studio/ui/theme/Theme.kt",
        "app/src/main/java/com/nexaforge/studio/feature/customization/CustomizationScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/customization/CustomizationViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/feature/prompt/PromptStudioScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/prompt/PromptStudioViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/feature/selection/SelectionViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/feature/refinement/RefinementViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/core/data/StudioDataViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/core/permissions/AndroidPermissionsHelper.kt",
        "app/src/main/java/com/nexaforge/studio/engine/generation/ImageGenerationEngine.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/MaskRefinementEngine.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/BitmapMaskCodec.kt",
        "app/src/main/java/com/nexaforge/studio/engine/segmentation/SegmentationEngine.kt",
        "app/src/main/java/com/nexaforge/studio/domain/model/SelectionModels.kt",
        "app/src/main/java/com/nexaforge/studio/domain/model/ProjectModels.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleModels.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleShowcaseRepository.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleShowcaseViewModel.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleHomeScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleCatalogScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleDetailsScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleContactScreen.kt",
        "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleShowroomArtwork.kt",
        "app/src/main/AndroidManifest.xml",
        "app/build.gradle.kts",
        "app/src/main/res/values/strings.xml",
        "app/src/main/res/values/themes.xml"
    )
    inputs.files(pathsToSync.map { File(repoRoot, it) }.filter { it.isFile })
    outputs.dir(assetsOutDir)
    doLast {
        pathsToSync.forEach { rel ->
            val src = File(repoRoot, rel)
            if (src.isFile) {
                val dst = File(assetsOutDir, rel)
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
        }
    }
}

if (usePrebuiltNative) {
    val verifyPrebuiltArm64Libs by tasks.registering {
        val staticArm64Dir = file("src/main/jniLibs/arm64-v8a")
        val prebuiltArm64Dir = File(prebuiltJniLibsDir.get(), "arm64-v8a")
        doLast {
            val allowedDtNeeded = setOf(
                "libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so",
                "libz.so", "libjnigraphics.so", "libOpenSLES.so", "libEGL.so",
                "libGLESv2.so", "libGLESv3.so", "libvulkan.so", "libcamera2ndk.so",
                "libmediandk.so", "libc++_shared.so", "libMNN.so", "libOpenCL.so"
            )
            val requiredJni = mapOf(
                "libnexaforge_native.so" to listOf(
                    "Java_com_nexaforge_studio_NexaForgeApp_nativeAbiInfo",
                    "Java_com_nexaforge_studio_NexaForgeApp_nativeParseWeightedPrompt",
                    "Java_com_nexaforge_studio_NexaForgeApp_nativeComputeChamferDistance"
                ),
                "libstable_diffusion_core.so" to listOf(
                    "Java_com_nexaforge_studio_NexaForgeApp_nativeSdCoreAbiInfo",
                    "Java_com_nexaforge_studio_service_ImageBackendService_nativeStartBackend",
                    "Java_com_nexaforge_studio_service_ImageBackendService_nativeStopBackend",
                    "Java_com_nexaforge_studio_service_ImageBackendService_nativeIsBackendRunning"
                )
            )
            val required = mapOf(
                "libMNN.so" to 500_000L,
                "libnexaforge_native.so" to 10_000L,
                "libstable_diffusion_core.so" to 500_000L
            )

            fun readCString(bytes: ByteArray, offset: Int): String {
                if (offset < 0 || offset >= bytes.size) return ""
                var end = offset
                while (end < bytes.size && bytes[end].toInt() != 0) end++
                return String(bytes, offset, end - offset, Charsets.UTF_8)
            }

            fun inspectElf64(libFile: File, strict16k: Boolean, expectedSymbols: List<String>): Set<String> {
                val bytes = libFile.readBytes()
                if (bytes.size < 64 ||
                    bytes[0] != 0x7f.toByte() ||
                    bytes[1] != 'E'.code.toByte() ||
                    bytes[2] != 'L'.code.toByte() ||
                    bytes[3] != 'F'.code.toByte()
                ) {
                    throw GradleException("Arquivo '${libFile.absolutePath}' não é um binário ELF válido.")
                }
                if (bytes[4].toInt() != 2 || bytes[5].toInt() != 1) {
                    throw GradleException("'${libFile.name}' deve ser ELF64 little-endian.")
                }
                val buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val eType = buf.getShort(16).toInt() and 0xFFFF
                val eMachine = buf.getShort(18).toInt() and 0xFFFF
                if (eType != 3) {
                    throw GradleException("'${libFile.name}' tem e_type=$eType (esperado ET_DYN=3).")
                }
                if (eMachine != 183) {
                    throw GradleException("'${libFile.name}' tem e_machine=$eMachine (esperado EM_AARCH64=183).")
                }

                val ePhOff = buf.getLong(32).toInt()
                val eShOff = buf.getLong(40).toInt()
                val ePhEntSize = buf.getShort(54).toInt() and 0xFFFF
                val ePhNum = buf.getShort(56).toInt() and 0xFFFF
                val eShEntSize = buf.getShort(58).toInt() and 0xFFFF
                val eShNum = buf.getShort(60).toInt() and 0xFFFF

                val loadSegs = mutableListOf<LongArray>()
                var dynOff = -1
                var dynSz = 0
                for (i in 0 until ePhNum) {
                    val off = ePhOff + i * ePhEntSize
                    if (off + 56 > bytes.size) break
                    val pType = buf.getInt(off)
                    val pOffset = buf.getLong(off + 8)
                    val pVaddr = buf.getLong(off + 16)
                    val pFileSz = buf.getLong(off + 32)
                    val pMemSz = buf.getLong(off + 40)
                    val pAlign = buf.getLong(off + 48)
                    if (pType == 1) {
                        loadSegs += longArrayOf(pVaddr, pFileSz, pMemSz, pOffset, pAlign)
                    } else if (pType == 2) {
                        dynOff = pOffset.toInt()
                        dynSz = pFileSz.toInt()
                    }
                }
                if (loadSegs.isEmpty()) {
                    throw GradleException("'${libFile.name}' não possui segmentos PT_LOAD.")
                }
                if (strict16k && loadSegs.any { it[4] < 16384L }) {
                    throw GradleException(
                        "'${libFile.name}' possui segmento PT_LOAD com alinhamento < 16384 bytes (incompatível com páginas de 16 KB do Android 15/16)."
                    )
                }

                fun vaddrToOffset(vaddr: Long): Int? {
                    for (seg in loadSegs) {
                        val sv = seg[0]
                        val sf = seg[1]
                        val sm = seg[2]
                        val so = seg[3]
                        val span = maxOf(sf, sm)
                        if (vaddr >= sv && vaddr < sv + span && (vaddr - sv) <= sf) {
                            return (so + (vaddr - sv)).toInt()
                        }
                    }
                    return null
                }

                val neededIdx = mutableListOf<Int>()
                val rpathIdx = mutableListOf<Int>()
                var dtStrTabVa: Long? = null
                if (dynOff >= 0 && dynSz > 0) {
                    var pos = dynOff
                    val end = minOf(bytes.size, dynOff + dynSz)
                    while (pos + 16 <= end) {
                        val dTag = buf.getLong(pos)
                        val dVal = buf.getLong(pos + 8)
                        pos += 16
                        if (dTag == 0L) break
                        when (dTag) {
                            1L -> neededIdx += dVal.toInt()
                            5L -> dtStrTabVa = dVal
                            15L, 29L -> rpathIdx += dVal.toInt()
                        }
                    }
                }

                val dynStrOff = dtStrTabVa?.let { vaddrToOffset(it) } ?: -1
                val neededNames = mutableSetOf<String>()
                if (dynStrOff >= 0) {
                    for (idx in rpathIdx) {
                        val rp = readCString(bytes, dynStrOff + idx)
                        if (rp.contains("com.termux") || rp.contains("/usr/lib")) {
                            throw GradleException("'${libFile.name}' contém RPATH/RUNPATH proibido: '$rp'")
                        }
                    }
                    for (idx in neededIdx) {
                        val dep = readCString(bytes, dynStrOff + idx)
                        neededNames += dep
                        if (dep.contains("/") || dep.contains(".so.") || dep.contains("com.termux") || dep !in allowedDtNeeded) {
                            throw GradleException("'${libFile.name}' referencia DT_NEEDED inválido/não-Android: '$dep'")
                        }
                    }
                }

                if (expectedSymbols.isNotEmpty() && eShOff > 0 && eShNum > 0 && eShEntSize >= 64) {
                    val foundSyms = mutableSetOf<String>()
                    for (i in 0 until eShNum) {
                        val soff = eShOff + i * eShEntSize
                        if (soff + 64 > bytes.size) break
                        val shType = buf.getInt(soff + 4)
                        if (shType == 11) { // SHT_DYNSYM
                            val symOff = buf.getLong(soff + 24).toInt()
                            val symSize = buf.getLong(soff + 32).toInt()
                            val shLink = buf.getInt(soff + 40)
                            val symEntSize = maxOf(24, buf.getLong(soff + 56).toInt())
                            val strOff = if (shLink in 0 until eShNum) {
                                buf.getLong(eShOff + shLink * eShEntSize + 24).toInt()
                            } else {
                                dynStrOff
                            }
                            if (strOff >= 0) {
                                val count = symSize / symEntSize
                                for (k in 0 until count) {
                                    val eOff = symOff + k * symEntSize
                                    if (eOff + 24 > bytes.size) break
                                    val stName = buf.getInt(eOff)
                                    val stInfo = bytes[eOff + 4].toInt() and 0xFF
                                    val stShndx = buf.getShort(eOff + 6).toInt() and 0xFFFF
                                    val bind = (stInfo ushr 4) and 0xF
                                    if (stShndx != 0 && (bind == 1 || bind == 2) && stName > 0) {
                                        foundSyms += readCString(bytes, strOff + stName)
                                    }
                                }
                            }
                        }
                    }
                    val missingSyms = expectedSymbols.filter { it !in foundSyms }
                    if (missingSyms.isNotEmpty()) {
                        throw GradleException("'${libFile.name}' não exporta símbolos JNI obrigatórios: ${missingSyms.joinToString()}")
                    }
                }
                return neededNames
            }

            val allNeeded = mutableSetOf<String>()
            required.forEach { (libName, minBytes) ->
                val inStatic = File(staticArm64Dir, libName)
                val inPrebuilt = File(prebuiltArm64Dir, libName)
                if (inStatic.isFile && inPrebuilt.isFile) {
                    throw GradleException(
                        "Biblioteca duplicada detectada: '$libName' existe em ambos " +
                            "${inStatic.absolutePath} e ${inPrebuilt.absolutePath}. " +
                            "Remova a cópia de termux-jniLibs para evitar falha em mergeDebugJniLibFolders."
                    )
                }
                val candidate = listOf(inPrebuilt, inStatic).firstOrNull { it.isFile }
                    ?: throw GradleException(
                        "Biblioteca ARM64 obrigatória ausente: '$libName'. " +
                            "Esperada em ${inPrebuilt.absolutePath} ou ${inStatic.absolutePath}. " +
                            "Execute ./scripts/termux_build_native.sh antes do ./gradlew assembleDebug."
                    )
                if (candidate.length() < minBytes) {
                    throw GradleException(
                        "Biblioteca ARM64 inválida/truncada: '${candidate.absolutePath}' " +
                            "tem apenas ${candidate.length()} bytes (mínimo esperado: $minBytes bytes)."
                    )
                }
                allNeeded += inspectElf64(
                    libFile = candidate,
                    strict16k = true,
                    expectedSymbols = requiredJni[libName].orEmpty()
                )
            }

            if ("libc++_shared.so" in allNeeded) {
                val cppShared = listOf(
                    File(prebuiltArm64Dir, "libc++_shared.so"),
                    File(staticArm64Dir, "libc++_shared.so")
                ).firstOrNull { it.isFile }
                    ?: throw GradleException(
                        "DT_NEEDED exige 'libc++_shared.so', mas ela não foi copiada para ${prebuiltArm64Dir.absolutePath}."
                    )
                inspectElf64(cppShared, strict16k = false, expectedSymbols = emptyList())
            }
        }
    }

    tasks.named("preBuild").configure {
        dependsOn(verifyPrebuiltArm64Libs)
    }
}

tasks.named("preBuild").configure {
    dependsOn(syncCustomizationSourcesAsset)
}
