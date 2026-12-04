cmake_minimum_required(VERSION 3.22.1)
project("nexaforge_native" LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Mantém inferência CPU rápida (-O3 + NDEBUG) mesmo em builds Debug do Android Studio,
# alinhado ao local-dream / MagicWX para evitar regressões de velocidade em CPU ARM64.
string(APPEND CMAKE_C_FLAGS " -O3 -DNDEBUG")
string(APPEND CMAKE_CXX_FLAGS " -O3 -DNDEBUG")

# ==============================================================================
# 1. Biblioteca JNI leve (`libnexaforge_native.so`)
#    Exporta nativeAbiInfo, nativeParseWeightedPrompt e nativeComputeChamferDistance.
# ==============================================================================
add_library(
    nexaforge_native
    SHARED
    nexaforge_jni.cpp
    image_backend/PromptProcessor.hpp
)

target_include_directories(
    nexaforge_native
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

find_library(
    log-lib
    log
)

target_link_libraries(
    nexaforge_native
    ${log-lib}
)

# ==============================================================================
# 2. Motor real Stable Diffusion 1.5 CPU (`libstable_diffusion_core.so`)
#    Portado de MagicWX (`magicwx_image_backend.cpp`) + Local Dream (`localdream/*.hpp`).
#    Empacotado como lib*.so em jniLibs e executado via ProcessBuilder pelo
#    ImageBackendService (`--type sd15cpu --model_dir ... --port ...`).
# ==============================================================================
set(NEXAFORGE_THIRD_PARTY_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party")
option(NEXAFORGE_FETCH_DEPS "Baixar automaticamente dependências C++ de terceiros via FetchContent" OFF)
option(NEXAFORGE_BUILD_SD_FROM_SOURCE "Compilar libstable_diffusion_core.so do código-fonte C++ em vez de usar o binário pré-compilado em jniLibs" OFF)

set(NEXAFORGE_PREBUILT_SD_CORE "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libstable_diffusion_core.so")
if(EXISTS "${NEXAFORGE_PREBUILT_SD_CORE}" AND NOT NEXAFORGE_BUILD_SD_FROM_SOURCE)
    message(STATUS "NexaForge: Usando motor nativo pré-compilado ${NEXAFORGE_PREBUILT_SD_CORE} (defina -DNEXAFORGE_BUILD_SD_FROM_SOURCE=ON para recompilar do C++).")
else()

set(NEXAFORGE_HAS_THIRD_PARTY TRUE)
foreach(_dep IN ITEMS cpp-httplib json stb xtl xsimd xtensor xtensor-blas mnn tokenizers-cpp)
    if(NOT EXISTS "${NEXAFORGE_THIRD_PARTY_DIR}/${_dep}")
        set(NEXAFORGE_HAS_THIRD_PARTY FALSE)
    endif()
endforeach()

if(NOT NEXAFORGE_HAS_THIRD_PARTY AND NEXAFORGE_FETCH_DEPS)
    include(FetchContent)
    set(FETCHCONTENT_BASE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}" CACHE PATH "" FORCE)
    FetchContent_Declare(cpp_httplib GIT_REPOSITORY https://github.com/yhirose/cpp-httplib.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/cpp-httplib")
    FetchContent_Declare(nlohmann_json GIT_REPOSITORY https://github.com/nlohmann/json.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/json")
    FetchContent_Declare(stb GIT_REPOSITORY https://github.com/nothings/stb.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/stb")
    FetchContent_Declare(xtl GIT_REPOSITORY https://github.com/xtensor-stack/xtl.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtl")
    FetchContent_Declare(xsimd GIT_REPOSITORY https://github.com/xtensor-stack/xsimd.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xsimd")
    FetchContent_Declare(xtensor GIT_REPOSITORY https://github.com/xtensor-stack/xtensor.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor")
    FetchContent_Declare(xtensor_blas GIT_REPOSITORY https://github.com/xtensor-stack/xtensor-blas.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor-blas")
    FetchContent_Declare(mnn GIT_REPOSITORY https://github.com/alibaba/MNN.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/mnn")
    FetchContent_Declare(tokenizers_cpp GIT_REPOSITORY https://github.com/xororz/tokenizers-cpp.git GIT_SHALLOW TRUE SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/tokenizers-cpp")
    FetchContent_Populate(cpp_httplib)
    FetchContent_Populate(nlohmann_json)
    FetchContent_Populate(stb)
    FetchContent_Populate(xtl)
    FetchContent_Populate(xsimd)
    FetchContent_Populate(xtensor)
    FetchContent_Populate(xtensor_blas)
    FetchContent_Populate(mnn)
    FetchContent_Populate(tokenizers_cpp)
    set(NEXAFORGE_HAS_THIRD_PARTY TRUE)
endif()

find_program(NEXAFORGE_CARGO cargo
    PATHS $ENV{HOME}/.cargo/bin /usr/local/bin /opt/homebrew/bin
    NO_DEFAULT_PATH)
if(NOT NEXAFORGE_CARGO)
    find_program(NEXAFORGE_CARGO cargo)
endif()

if(NEXAFORGE_HAS_THIRD_PARTY AND NEXAFORGE_CARGO)
    message(STATUS "NexaForge: Construindo executável nativo completo libstable_diffusion_core.so (MNN CPU SD 1.5)")

    if(ANDROID)
        if(NOT DEFINED ANDROID_TOOLCHAIN_ROOT AND DEFINED ANDROID_NDK_ROOT)
            file(GLOB _prebuilt_toolchains "${ANDROID_NDK_ROOT}/toolchains/llvm/prebuilt/*")
            list(GET _prebuilt_toolchains 0 ANDROID_TOOLCHAIN_ROOT)
        endif()
        if(NOT DEFINED ANDROID_NATIVE_API_LEVEL)
            set(ANDROID_NATIVE_API_LEVEL ${ANDROID_PLATFORM_LEVEL})
        endif()
    endif()

    set(TOKENIZERS_CPP_CARGO_COMMAND "${NEXAFORGE_CARGO}" CACHE STRING "cargo full path" FORCE)
    set(TOKENIZERS_CPP_RUST_FLAGS "--cap-lints=allow" CACHE STRING "" FORCE)
    add_subdirectory("${NEXAFORGE_THIRD_PARTY_DIR}/tokenizers-cpp" tokenizers EXCLUDE_FROM_ALL)

    set(MNN_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(MNN_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
    set(MNN_LOW_MEMORY ON CACHE BOOL "" FORCE)
    set(MNN_CPU_WEIGHT_DEQUANT_GEMM ON CACHE BOOL "" FORCE)
    set(MNN_BUILD_FOR_ANDROID ON CACHE BOOL "" FORCE)
    set(MNN_BUILD_FOR_ANDROID_COMMAND ON CACHE BOOL "" FORCE)
    set(MNN_USE_LOGCAT OFF CACHE BOOL "" FORCE)
    set(MNN_OPENCL ON CACHE BOOL "" FORCE)
    set(MNN_SUPPORT_TRANSFORMER_FUSE ON CACHE BOOL "" FORCE)
    add_subdirectory("${NEXAFORGE_THIRD_PARTY_DIR}/mnn" mnn_build EXCLUDE_FROM_ALL)

    add_executable(stable_diffusion_core
        stable_diffusion_core.cpp
    )

    set_target_properties(stable_diffusion_core PROPERTIES
        OUTPUT_NAME "libstable_diffusion_core.so"
    )

    target_include_directories(stable_diffusion_core PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/localdream"
        "${CMAKE_CURRENT_SOURCE_DIR}"
        "${NEXAFORGE_THIRD_PARTY_DIR}/cpp-httplib"
        "${NEXAFORGE_THIRD_PARTY_DIR}/json/include/nlohmann"
        "${NEXAFORGE_THIRD_PARTY_DIR}/json/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/stb"
        "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/xtl/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/xsimd/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor-blas/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/mnn/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/tokenizers-cpp/include"
    )

    target_compile_definitions(stable_diffusion_core PRIVATE
        XTENSOR_USE_XSIMD
    )

    target_link_options(stable_diffusion_core PRIVATE "-Wl,-z,max-page-size=16384")

    target_link_libraries(stable_diffusion_core
        android
        ${log-lib}
        MNN
        tokenizers_cpp
    )
else()
    message(WARNING
        "NexaForge: Dependências C++/Rust ausentes para compilar libstable_diffusion_core.so "
        "(third_party completo=${NEXAFORGE_HAS_THIRD_PARTY}, cargo='${NEXAFORGE_CARGO}'). "
        "Execute ./scripts/fetch_native_deps.sh e instale rustup + target aarch64-linux-android, "
        "ou compile com -DNEXAFORGE_FETCH_DEPS=ON.")
endif()
endif()
