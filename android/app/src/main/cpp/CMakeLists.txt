cmake_minimum_required(VERSION 3.22.1)
set(CMAKE_POLICY_VERSION_MINIMUM "3.10")
project("nexaforge_native" LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Mantém inferência CPU rápida (-O3 + NDEBUG) mesmo em builds Debug do Android Studio,
# alinhado ao local-dream / MagicWX para evitar regressões de velocidade em CPU ARM64.
string(APPEND CMAKE_C_FLAGS " -O3 -DNDEBUG")
string(APPEND CMAKE_CXX_FLAGS " -O3 -DNDEBUG -fexceptions -frtti")
add_compile_definitions(_GNU_SOURCE)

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

target_link_options(
    nexaforge_native
    PRIVATE
    "-Wl,-z,max-page-size=16384"
)

target_link_libraries(
    nexaforge_native
    ${log-lib}
)

# ==============================================================================
# 2. Motor real Stable Diffusion 1.5 CPU (`libstable_diffusion_core.so`)
#    Portado de MagicWX (`magicwx_image_backend.cpp`) + Local Dream (`localdream/*.hpp`).
#    Compilado como biblioteca compartilhada Android verdadeira (`SHARED`),
#    empacotado automaticamente pelo AGP em `lib/arm64-v8a/libstable_diffusion_core.so`
#    e carregado via `System.loadLibrary("stable_diffusion_core")` no ImageBackendService.
# ==============================================================================
set(NEXAFORGE_THIRD_PARTY_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party")
option(NEXAFORGE_FETCH_DEPS "Baixar automaticamente dependências C++ de terceiros via FetchContent" ON)
option(NEXAFORGE_REQUIRE_SD_CORE "Falhar a compilação CMake se libstable_diffusion_core.so não puder ser compilada" ON)

set(NEXAFORGE_HAS_THIRD_PARTY TRUE)
foreach(_dep IN ITEMS cpp-httplib json stb xtl xsimd xtensor xtensor-blas mnn tokenizers-cpp)
    if(NOT EXISTS "${NEXAFORGE_THIRD_PARTY_DIR}/${_dep}")
        set(NEXAFORGE_HAS_THIRD_PARTY FALSE)
    endif()
endforeach()

if(NOT NEXAFORGE_HAS_THIRD_PARTY AND NEXAFORGE_FETCH_DEPS)
    include(FetchContent)
    set(FETCHCONTENT_BASE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}" CACHE PATH "" FORCE)
    # Versões e commits validados e compatíveis entre si (C++17 + MNN 3.6.1 + xtensor 0.25.0)
    FetchContent_Declare(cpp_httplib
        GIT_REPOSITORY https://github.com/yhirose/cpp-httplib.git
        GIT_TAG v0.18.7
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/cpp-httplib")
    FetchContent_Declare(nlohmann_json
        GIT_REPOSITORY https://github.com/nlohmann/json.git
        GIT_TAG v3.11.3
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/json")
    FetchContent_Declare(stb
        GIT_REPOSITORY https://github.com/nothings/stb.git
        GIT_TAG 904aa67e1e2d1dec92959df63e700b166d5c1022
        GIT_SHALLOW FALSE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/stb")
    FetchContent_Declare(xtl
        GIT_REPOSITORY https://github.com/xtensor-stack/xtl.git
        GIT_TAG 0.7.7
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtl")
    FetchContent_Declare(xsimd
        GIT_REPOSITORY https://github.com/xtensor-stack/xsimd.git
        GIT_TAG 12.1.1
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xsimd")
    FetchContent_Declare(xtensor
        GIT_REPOSITORY https://github.com/xtensor-stack/xtensor.git
        GIT_TAG 0.25.0
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor")
    FetchContent_Declare(xtensor_blas
        GIT_REPOSITORY https://github.com/xtensor-stack/xtensor-blas.git
        GIT_TAG 0.21.0
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor-blas")
    FetchContent_Declare(mnn
        GIT_REPOSITORY https://github.com/alibaba/MNN.git
        GIT_TAG 3.6.1
        GIT_SHALLOW TRUE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/mnn")
    FetchContent_Declare(tokenizers_cpp
        GIT_REPOSITORY https://github.com/xororz/tokenizers-cpp.git
        GIT_TAG 1dbea2476a5bd36a1c4bd53485cca7d05668ff06
        GIT_SHALLOW FALSE
        SOURCE_DIR "${NEXAFORGE_THIRD_PARTY_DIR}/tokenizers-cpp")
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
    PATHS $ENV{HOME}/.cargo/bin /data/data/com.termux/files/usr/bin /usr/local/bin /opt/homebrew/bin
    NO_DEFAULT_PATH)
if(NOT NEXAFORGE_CARGO)
    find_program(NEXAFORGE_CARGO cargo)
endif()

if(NEXAFORGE_HAS_THIRD_PARTY AND NEXAFORGE_CARGO)
    message(STATUS "NexaForge: Construindo biblioteca compartilhada nativa libstable_diffusion_core.so (MNN CPU SD 1.5)")

    # Garante correção idempotente para Clang no xtensor 0.25.0 (Clang reporta __GNUC__ == 4)
    set(_xtensor_traits "${NEXAFORGE_THIRD_PARTY_DIR}/xtensor/include/xtensor/xexpression_traits.hpp")
    if(EXISTS "${_xtensor_traits}")
        file(READ "${_xtensor_traits}" _xtensor_traits_src)
        string(FIND "${_xtensor_traits_src}" "defined(__clang__)" _xtensor_has_clang)
        if(_xtensor_has_clang EQUAL -1)
            string(REPLACE
                "#if defined(__GNUC__) && (__GNUC__ > 6)"
                "#if (defined(__GNUC__) && (__GNUC__ > 6)) || defined(__clang__)"
                _xtensor_traits_patched "${_xtensor_traits_src}")
            if(NOT _xtensor_traits_patched STREQUAL _xtensor_traits_src)
                file(WRITE "${_xtensor_traits}" "${_xtensor_traits_patched}")
                message(STATUS "NexaForge: Patch Clang aplicado em xtensor/xexpression_traits.hpp")
            endif()
        endif()
    endif()

    if(ANDROID)
        set(_nexaforge_ndk_dir "")
        if(DEFINED ANDROID_NDK_ROOT AND EXISTS "${ANDROID_NDK_ROOT}")
            set(_nexaforge_ndk_dir "${ANDROID_NDK_ROOT}")
        elseif(DEFINED ANDROID_NDK AND EXISTS "${ANDROID_NDK}")
            set(_nexaforge_ndk_dir "${ANDROID_NDK}")
        elseif(DEFINED CMAKE_ANDROID_NDK AND EXISTS "${CMAKE_ANDROID_NDK}")
            set(_nexaforge_ndk_dir "${CMAKE_ANDROID_NDK}")
        elseif(DEFINED ENV{ANDROID_NDK_ROOT} AND EXISTS "$ENV{ANDROID_NDK_ROOT}")
            set(_nexaforge_ndk_dir "$ENV{ANDROID_NDK_ROOT}")
        elseif(DEFINED ENV{ANDROID_NDK_HOME} AND EXISTS "$ENV{ANDROID_NDK_HOME}")
            set(_nexaforge_ndk_dir "$ENV{ANDROID_NDK_HOME}")
        endif()
        if((NOT DEFINED ANDROID_TOOLCHAIN_ROOT OR ANDROID_TOOLCHAIN_ROOT STREQUAL "") AND NOT _nexaforge_ndk_dir STREQUAL "")
            file(GLOB _prebuilt_toolchains "${_nexaforge_ndk_dir}/toolchains/llvm/prebuilt/*")
            if(_prebuilt_toolchains)
                list(GET _prebuilt_toolchains 0 ANDROID_TOOLCHAIN_ROOT)
            elseif(EXISTS "${_nexaforge_ndk_dir}/bin")
                set(ANDROID_TOOLCHAIN_ROOT "${_nexaforge_ndk_dir}")
            endif()
        endif()
        if(NOT DEFINED ANDROID_NATIVE_API_LEVEL OR ANDROID_NATIVE_API_LEVEL STREQUAL "")
            if(DEFINED ANDROID_PLATFORM_LEVEL AND NOT ANDROID_PLATFORM_LEVEL STREQUAL "")
                set(ANDROID_NATIVE_API_LEVEL "${ANDROID_PLATFORM_LEVEL}")
            elseif(DEFINED ANDROID_PLATFORM AND ANDROID_PLATFORM MATCHES "android-([0-9]+)")
                set(ANDROID_NATIVE_API_LEVEL "${CMAKE_MATCH_1}")
            else()
                set(ANDROID_NATIVE_API_LEVEL "28")
            endif()
        endif()
    endif()

    set(MSGPACK_BUILD_DOCS OFF CACHE BOOL "Build msgpack documentation" FORCE)
    set(MSGPACK_BUILD_TESTS OFF CACHE BOOL "Build msgpack tests" FORCE)
    set(TOKENIZERS_CPP_CARGO_COMMAND "${NEXAFORGE_CARGO}" CACHE STRING "cargo full path" FORCE)
    set(TOKENIZERS_CPP_RUST_FLAGS "--cap-lints=allow" CACHE STRING "" FORCE)
    add_subdirectory("${NEXAFORGE_THIRD_PARTY_DIR}/tokenizers-cpp" tokenizers EXCLUDE_FROM_ALL)

    set(MNN_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(MNN_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
    set(MNN_LOW_MEMORY ON CACHE BOOL "" FORCE)
    set(MNN_ARM82 ON CACHE BOOL "" FORCE)
    set(MNN_BUILD_FOR_ANDROID ON CACHE BOOL "" FORCE)
    set(MNN_BUILD_FOR_ANDROID_COMMAND ON CACHE BOOL "" FORCE)
    set(MNN_USE_LOGCAT OFF CACHE BOOL "" FORCE)
    set(MNN_OPENCL ON CACHE BOOL "" FORCE)
    set(MNN_SUPPORT_TRANSFORMER_FUSE ON CACHE BOOL "" FORCE)
    add_subdirectory("${NEXAFORGE_THIRD_PARTY_DIR}/mnn" mnn_build EXCLUDE_FROM_ALL)

    add_library(stable_diffusion_core SHARED
        stable_diffusion_core.cpp
    )

    target_include_directories(stable_diffusion_core PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/localdream"
        "${CMAKE_CURRENT_SOURCE_DIR}"
        "${NEXAFORGE_THIRD_PARTY_DIR}/cpp-httplib"
        "${NEXAFORGE_THIRD_PARTY_DIR}/json/include/nlohmann"
        "${NEXAFORGE_THIRD_PARTY_DIR}/json/include"
        "${NEXAFORGE_THIRD_PARTY_DIR}/stb"
        "${NEXAFORGE_THIRD_PARTY_DIR}/stb/deprecated"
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

    target_link_options(stable_diffusion_core PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,--exclude-libs,ALL"
    )

    target_link_libraries(stable_diffusion_core
        android
        ${log-lib}
        MNN
        tokenizers_cpp
    )
else()
    if(NEXAFORGE_REQUIRE_SD_CORE)
        message(FATAL_ERROR
            "NexaForge: Dependências C++/Rust ausentes para compilar libstable_diffusion_core.so "
            "(third_party completo=${NEXAFORGE_HAS_THIRD_PARTY}, cargo='${NEXAFORGE_CARGO}'). "
            "Execute ./scripts/fetch_native_deps.sh e instale Rust/Cargo com suporte a aarch64-linux-android, "
            "ou compile com -DNEXAFORGE_FETCH_DEPS=ON.")
    else()
        message(WARNING
            "NexaForge: Dependências C++/Rust ausentes para compilar libstable_diffusion_core.so "
            "(third_party completo=${NEXAFORGE_HAS_THIRD_PARTY}, cargo='${NEXAFORGE_CARGO}'). "
            "Execute ./scripts/fetch_native_deps.sh e instale Rust/Cargo com suporte a aarch64-linux-android, "
            "ou compile com -DNEXAFORGE_FETCH_DEPS=ON.")
    endif()
endif()
