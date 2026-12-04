plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.nexaforge.studio"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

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

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                if (System.getenv("CI") == "true") {
                    arguments += listOf("-DNEXAFORGE_REQUIRE_SD_CORE=ON")
                }
            }
        }
    }

    val sdCoreDebugJniDir = layout.buildDirectory.dir("generated/sdCoreJniLibs/debug")
    val sdCoreReleaseJniDir = layout.buildDirectory.dir("generated/sdCoreJniLibs/release")

    val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
        ?: System.getenv("NEXAFORGE_KEYSTORE_PATH")
    val hasReleaseKeystore = !releaseKeystorePath.isNullOrBlank() && file(releaseKeystorePath).isFile

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                    ?: System.getenv("NEXAFORGE_KEYSTORE_PASSWORD")
                    ?: ""
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                    ?: System.getenv("NEXAFORGE_KEY_ALIAS")
                    ?: ""
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
                    ?: System.getenv("NEXAFORGE_KEY_PASSWORD")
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
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DNEXAFORGE_SD_CORE_OUTPUT_DIR=${sdCoreDebugJniDir.get().asFile.absolutePath}"
                    )
                }
            }
        }
        release {
            // Usa keystore de produção quando configurado via GitHub Secrets;
            // caso contrário usa assinatura debug para manter o APK instalável direto do Actions.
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
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DNEXAFORGE_SD_CORE_OUTPUT_DIR=${sdCoreReleaseJniDir.get().asFile.absolutePath}"
                    )
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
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

    sourceSets {
        getByName("debug") {
            jniLibs.srcDir(sdCoreDebugJniDir)
        }
        getByName("release") {
            jniLibs.srcDir(sdCoreReleaseJniDir)
        }
    }

    packaging {
        jniLibs {
            // Executável nativo libstable_diffusion_core.so é invocado via ProcessBuilder;
            // precisa ser extraído em nativeLibraryDir na instalação do APK.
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

tasks.named("preBuild").configure {
    dependsOn(syncCustomizationSourcesAsset)
}

tasks.matching { it.name == "mergeDebugJniLibFolders" }.configureEach {
    dependsOn("externalNativeBuildDebug")
}

tasks.matching { it.name == "mergeReleaseJniLibFolders" }.configureEach {
    dependsOn("externalNativeBuildRelease")
}
