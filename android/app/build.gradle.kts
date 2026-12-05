plugins {
    id("com.android.application")
    id("kotlin-android")
    id("dev.flutter.flutter-gradle-plugin")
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
        versionCode = flutter.versionCode
        versionName = flutter.versionName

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

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    androidResources {
        noCompress += listOf("mnn", "weight", "mtok", "json", "bin", "tflite", "onnx")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

flutter {
    source = "../.."
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.exifinterface:exifinterface:1.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // IA 1 (ML Kit + TFLite) e IA 2 (ONNX Runtime u2net_human_seg)
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
}
