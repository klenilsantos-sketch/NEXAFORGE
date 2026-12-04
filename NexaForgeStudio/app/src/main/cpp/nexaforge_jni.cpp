#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <sstream>
#include <string>
#include <vector>

#include "image_backend/PromptProcessor.hpp"

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexaforge_studio_NexaForgeApp_nativeAbiInfo(
    JNIEnv* env,
    jobject /* this */
) {
#if defined(__aarch64__)
    const std::string abi = "arm64-v8a";
#else
    const std::string abi = "unsupported-abi";
#endif
    return env->NewStringUTF(abi.c_str());
}

/**
 * Parser nativo C++ de prompts ponderados (Local Dream PromptProcessor.hpp).
 * Retorna linhas "token|peso" para uso direto em Kotlin/NDK sem alocar Python ou API externa.
 */
extern "C" JNIEXPORT jstring JNICALL
Java_com_nexaforge_studio_NexaForgeApp_nativeParseWeightedPrompt(
    JNIEnv* env,
    jobject /* this */,
    jstring prompt_jstr
) {
    if (prompt_jstr == nullptr) {
        return env->NewStringUTF("");
    }
    const char* raw = env->GetStringUTFChars(prompt_jstr, nullptr);
    std::string prompt(raw ? raw : "");
    if (raw != nullptr) {
        env->ReleaseStringUTFChars(prompt_jstr, raw);
    }

    nexaforge::PromptProcessor processor(false);
    auto tokens = processor.process(prompt);

    std::ostringstream oss;
    for (size_t i = 0; i < tokens.size(); ++i) {
        if (tokens[i].text == ",") continue;
        if (i > 0) oss << "\n";
        oss << tokens[i].text << "|" << tokens[i].weight;
    }
    return env->NewStringUTF(oss.str().c_str());
}

/**
 * Transformação 3-4 Chamfer nativa em C++ (alinhada ao MagicWX InpaintBlendUtils)
 * para cálculo rápido de distância de máscara em CPU ARM64.
 */
extern "C" JNIEXPORT jintArray JNICALL
Java_com_nexaforge_studio_NexaForgeApp_nativeComputeChamferDistance(
    JNIEnv* env,
    jobject /* this */,
    jintArray mask_pixels,
    jint width,
    jint height
) {
    if (mask_pixels == nullptr || width <= 0 || height <= 0) {
        return nullptr;
    }
    jsize len = env->GetArrayLength(mask_pixels);
    if (len < width * height) {
        return nullptr;
    }

    jint* src = env->GetIntArrayElements(mask_pixels, nullptr);
    const int total = width * height;
    const int32_t FAR = 1 << 28;
    std::vector<jint> dist(total, FAR);

    bool any_painted = false;
    for (int i = 0; i < total; ++i) {
        uint32_t px = static_cast<uint32_t>(src[i]);
        uint32_t a = (px >> 24) & 0xFF;
        uint32_t r = (px >> 16) & 0xFF;
        uint32_t g = (px >> 8) & 0xFF;
        uint32_t b = px & 0xFF;
        if (a >= 128 && std::max({r, g, b}) >= 128) {
            dist[i] = 0;
            any_painted = true;
        }
    }
    env->ReleaseIntArrayElements(mask_pixels, src, JNI_ABORT);

    if (!any_painted) {
        return nullptr;
    }

    constexpr int STRAIGHT = 3;
    constexpr int DIAGONAL = 4;

    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            int i = y * width + x;
            int d = dist[i];
            if (d == 0) continue;
            if (x > 0) d = std::min(d, dist[i - 1] + STRAIGHT);
            if (y > 0) {
                d = std::min(d, dist[i - width] + STRAIGHT);
                if (x > 0) d = std::min(d, dist[i - width - 1] + DIAGONAL);
                if (x < width - 1) d = std::min(d, dist[i - width + 1] + DIAGONAL);
            }
            dist[i] = d;
        }
    }

    for (int y = height - 1; y >= 0; --y) {
        for (int x = width - 1; x >= 0; --x) {
            int i = y * width + x;
            int d = dist[i];
            if (d == 0) continue;
            if (x < width - 1) d = std::min(d, dist[i + 1] + STRAIGHT);
            if (y < height - 1) {
                d = std::min(d, dist[i + width] + STRAIGHT);
                if (x < width - 1) d = std::min(d, dist[i + width + 1] + DIAGONAL);
                if (x > 0) d = std::min(d, dist[i + width - 1] + DIAGONAL);
            }
            dist[i] = d;
        }
    }

    jintArray out = env->NewIntArray(total);
    if (out != nullptr) {
        env->SetIntArrayRegion(out, 0, total, dist.data());
    }
    return out;
}
