#!/usr/bin/env bash
set -euo pipefail

# Compila nativamente em ARM64 (Termux ou NDK ARM64) as bibliotecas reais:
#   - libnexaforge_native.so
#   - libstable_diffusion_core.so (MNN CPU Stable Diffusion 1.5 + tokenizers-cpp/Rust)
# e coloca o resultado em app/build/termux-jniLibs/arm64-v8a/ para empacotamento via Gradle.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    echo "[ERRO] O projeto está em armazenamento compartilhado ($PROJECT_ROOT), onde Android bloqueia execução (noexec) e symlinks."
    echo "Mova/extraia dentro da home do Termux (ex.: ~/NexaForge/NexaForgeStudio)."
    exit 1
    ;;
esac

SKIP_FETCH=false
CLEAN_BUILD=false
FORCE_REBUILD=false
JOBS="${NEXAFORGE_NATIVE_JOBS:-1}"

for arg in "$@"; do
  case "$arg" in
    --skip-fetch) SKIP_FETCH=true ;;
    --clean) CLEAN_BUILD=true ;;
    --force) FORCE_REBUILD=true ;;
    *)
      echo "Uso: $0 [--skip-fetch] [--clean] [--force]"
      exit 2
      ;;
  esac
done

PREFIX_DIR="${PREFIX:-/data/data/com.termux/files/usr}"
BUILD_DIR="$PROJECT_ROOT/app/build/termux-native-build"
TOOLCHAIN_DIR="$PROJECT_ROOT/app/build/termux-toolchain"
SYSROOT_LIB_DIR="$TOOLCHAIN_DIR/sysroot-lib"
OUT_JNILIBS_DIR="$PROJECT_ROOT/app/build/termux-jniLibs/arm64-v8a"
CPP_SRC_DIR="$PROJECT_ROOT/app/src/main/cpp"

if [ "$CLEAN_BUILD" = true ]; then
  echo "[LIMPEZA] Removendo $BUILD_DIR, $TOOLCHAIN_DIR e $OUT_JNILIBS_DIR..."
  rm -rf "$BUILD_DIR" "$TOOLCHAIN_DIR" "$OUT_JNILIBS_DIR"
fi

chmod +x "$PROJECT_ROOT/scripts/fetch_native_deps.sh" "$SCRIPT_DIR/verify_arm64_elf.py" 2>/dev/null || true

if [ "$SKIP_FETCH" = false ]; then
  "$PROJECT_ROOT/scripts/fetch_native_deps.sh"
fi

# Evita recompilacoes desnecessarias quando as .so ARM64 ja existem, sao validas e mais recentes que os fontes C++
if [ "$CLEAN_BUILD" = false ] && [ "$FORCE_REBUILD" = false ] && \
   [ -f "$OUT_JNILIBS_DIR/libnexaforge_native.so" ] && \
   [ -f "$OUT_JNILIBS_DIR/libstable_diffusion_core.so" ]; then
  if python3 - "$SCRIPT_DIR" "$CPP_SRC_DIR" "$OUT_JNILIBS_DIR" << 'PY'
import os, sys
from pathlib import Path

script_dir, cpp_dir, out_dir = sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3])
sys.path.insert(0, script_dir)
import verify_arm64_elf as v

so_native = out_dir / "libnexaforge_native.so"
so_sd = out_dir / "libstable_diffusion_core.so"
oldest_out = min(so_native.stat().st_mtime, so_sd.stat().st_mtime)

watch_files = [cpp_dir / "CMakeLists.txt", cpp_dir / "nexaforge_jni.cpp", cpp_dir / "stable_diffusion_core.cpp"]
for sub in ("image_backend", "localdream"):
    sub_dir = cpp_dir / sub
    if sub_dir.is_dir():
        watch_files.extend(p for p in sub_dir.rglob("*") if p.is_file())

for wf in watch_files:
    if wf.exists() and wf.stat().st_mtime > oldest_out:
        sys.exit(1)

needs_cpp = False
for lib in (so_native, so_sd):
    rc = v.validate_so_file(str(lib), strict_16k=True, strict_dt_needed=True, check_jni=True)
    if rc != 0:
        sys.exit(1)
    info = v.parse_elf64(lib.read_bytes())
    if "libc++_shared.so" in info["needed"]:
        needs_cpp = True

if needs_cpp and not (out_dir / "libc++_shared.so").is_file():
    sys.exit(1)
sys.exit(0)
PY
  then
    echo "[SKIP] Bibliotecas ARM64 nativas ja compiladas, validas e atualizadas; reutilizando sem recompilar."
    ls -lh "$OUT_JNILIBS_DIR"
    exit 0
  fi
fi

# Limpa variaveis de host que podem contaminar o link Bionic/Android
unset LIBRARY_PATH LD_LIBRARY_PATH CFLAGS CXXFLAGS LDFLAGS CPATH || true

for req in cmake cargo rustc clang clang++ python3; do
  if ! command -v "$req" >/dev/null 2>&1; then
    echo "[ERRO] Ferramenta obrigatoria ausente: '$req'."
    echo "Execute bash scripts/termux_setup_env.sh para instalar os pacotes necessarios."
    exit 1
  fi
done

if command -v rustup >/dev/null 2>&1; then
  if ! rustup target list --installed 2>/dev/null | grep -qx "aarch64-linux-android"; then
    echo "[RUST] Adicionando target aarch64-linux-android via rustup..."
    rustup target add aarch64-linux-android
  fi
fi

mkdir -p "$BUILD_DIR" "$TOOLCHAIN_DIR/bin" "$SYSROOT_LIB_DIR" "$OUT_JNILIBS_DIR"

# 1. Verifica se há um Android NDK executável nativamente em ARM64
ARM64_NDK_DIR=""
for cand in "${ANDROID_NDK_ROOT:-}" "${ANDROID_NDK_HOME:-}" "${ANDROID_HOME:-$HOME/android-sdk}"/ndk/* "$HOME"/android-ndk*; do
  if [ -n "$cand" ] && [ -f "$cand/build/cmake/android.toolchain.cmake" ]; then
    CLANG_PROBE="$(find "$cand/toolchains/llvm/prebuilt" -maxdepth 3 -name "aarch64-linux-android28-clang" 2>/dev/null | head -n 1 || true)"
    if [ -n "$CLANG_PROBE" ] && "$CLANG_PROBE" --version >/dev/null 2>&1; then
      ARM64_NDK_DIR="$cand"
      break
    fi
  fi
done

CMAKE_TOOLCHAIN_ARG=""
EXTRA_CMAKE_ARGS=()

if [ -n "$ARM64_NDK_DIR" ]; then
  echo "[TOOLCHAIN] Android NDK ARM64 detectado: $ARM64_NDK_DIR"
  NDK_BIN_DIR="$(dirname "$(find "$ARM64_NDK_DIR/toolchains/llvm/prebuilt" -maxdepth 3 -name "aarch64-linux-android28-clang" | head -n 1)")"
  export ANDROID_NDK_ROOT="$ARM64_NDK_DIR"
  export ANDROID_NDK_HOME="$ARM64_NDK_DIR"
  export CC_aarch64_linux_android="$NDK_BIN_DIR/aarch64-linux-android28-clang"
  export CXX_aarch64_linux_android="$NDK_BIN_DIR/aarch64-linux-android28-clang++"
  export AR_aarch64_linux_android="$NDK_BIN_DIR/llvm-ar"
  export RANLIB_aarch64_linux_android="$NDK_BIN_DIR/llvm-ranlib"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK_BIN_DIR/aarch64-linux-android28-clang"

  CMAKE_TOOLCHAIN_ARG="-DCMAKE_TOOLCHAIN_FILE=$ARM64_NDK_DIR/build/cmake/android.toolchain.cmake"
  EXTRA_CMAKE_ARGS+=(
    "-DANDROID_ABI=arm64-v8a"
    "-DANDROID_PLATFORM=android-28"
    "-DANDROID_STL=c++_static"
  )
else
  echo "[TOOLCHAIN] Configurando toolchain Android API 28 isolada (Termux clang + ndk-sysroot)..."
  if [ ! -f "$PREFIX_DIR/include/android/log.h" ] || [ ! -f "$PREFIX_DIR/include/jni.h" ]; then
    echo "[ERRO] Termux ndk-sysroot não encontrado ($PREFIX_DIR/include/android/log.h)."
    echo "Instale com: pkg install -y ndk-sysroot"
    exit 1
  fi

  REAL_CLANG="$(command -v clang)"
  REAL_CLANGXX="$(command -v clang++)"
  REAL_AR="$(command -v llvm-ar || command -v ar)"
  REAL_RANLIB="$(command -v llvm-ranlib || command -v ranlib)"

  # Isola apenas bibliotecas Bionic/NDK reais em SYSROOT_LIB_DIR para nunca linkar libs de host Termux (ex.: libz.so.1)
  rm -rf "$SYSROOT_LIB_DIR"
  mkdir -p "$SYSROOT_LIB_DIR"
  python3 - "$PREFIX_DIR" "$SYSROOT_LIB_DIR" << 'PY'
import os, shutil, struct, sys
from pathlib import Path

prefix = Path(sys.argv[1])
dest = Path(sys.argv[2])

search_dirs = [
    prefix / "opt" / "ndk-sysroot" / "usr" / "lib" / "aarch64-linux-android" / "28",
    prefix / "opt" / "ndk-sysroot" / "usr" / "lib" / "aarch64-linux-android",
    prefix / "opt" / "ndk-multilib" / "aarch64-linux-android" / "lib64",
    prefix / "opt" / "ndk-multilib" / "aarch64-linux-android" / "lib",
    prefix / "aarch64-linux-android" / "lib" / "28",
    prefix / "aarch64-linux-android" / "lib",
    prefix / "lib",
]

allowed_exact = {
    "crtbegin_dynamic.o",
    "crtbegin_so.o",
    "crtend_android.o",
    "crtend_so.o",
    "libc.so",
    "libc.a",
    "libm.so",
    "libm.a",
    "libdl.so",
    "liblog.so",
    "libandroid.so",
    "libz.so",
    "libjnigraphics.so",
    "libOpenSLES.so",
    "libEGL.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libvulkan.so",
    "libcamera2ndk.so",
    "libmediandk.so",
    "libcompiler_rt-extras.a",
    "libunwind.a",
    "libgcc.a",
    "libc++.a",
    "libc++abi.a",
    "libc++_static.a",
    "libc++_shared.so",
    "libatomic.a",
}

def read_elf_soname(path: Path):
    data = path.read_bytes()
    if len(data) < 64 or data[:4] != b"\x7fELF" or data[4] != 2:
        return None, False
    e_type, e_machine, _v, _ent, e_phoff, _shoff, _f, _eh, e_phentsize, e_phnum, _shs, _shn, _str = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    if e_machine != 183 or e_type != 3:
        return None, False
    loads = []
    dyn = None
    for i in range(e_phnum):
        p_type, _pf, p_off, p_va, _pa, p_fs, p_ms, _al = struct.unpack_from("<IIQQQQQQ", data, e_phoff + i * e_phentsize)
        if p_type == 1:
            loads.append((p_va, p_fs, p_ms, p_off))
        elif p_type == 2:
            dyn = (p_off, p_fs)
    if not dyn:
        return None, True
    def v2o(va):
        for sv, sf, sm, so in loads:
            if sv <= va < sv + max(sf, sm) and (va - sv) <= sf:
                return so + (va - sv)
        return None
    soname_idx = None
    strtab_va = None
    pos, end = dyn[0], min(len(data), dyn[0] + dyn[1])
    while pos + 16 <= end:
        tag, val = struct.unpack_from("<qQ", data, pos)
        pos += 16
        if tag == 0:
            break
        elif tag == 14:
            soname_idx = val
        elif tag == 5:
            strtab_va = val
    if soname_idx is not None and strtab_va is not None:
        so_off = v2o(strtab_va)
        if so_off is not None:
            start = so_off + soname_idx
            e = data.find(b"\x00", start)
            return data[start:e].decode("utf-8", errors="replace"), True
    return None, True

staged = []
for name in sorted(allowed_exact):
    for d in search_dirs:
        cand = d / name
        if not cand.exists() or cand.is_dir():
            continue
        if name.endswith(".so"):
            real_cand = cand.resolve()
            soname, is_elf = read_elf_soname(real_cand)
            if is_elf and soname and soname != name:
                # Rejeita ex.: libz.so -> libz.so.1 do ambiente Termux CLI
                continue
        shutil.copy2(cand.resolve(), dest / name)
        staged.append(f"{name}<-{d}")
        break

print(f"[SYSROOT] {len(staged)} arquivo(s) Android/NDK isolado(s) em {dest}")
PY

  # Detecta se libc++ estática pode ser usada sem libc++_shared.so
  CPP_LINK_MODE="shared"
  PROBE_CPP="$TOOLCHAIN_DIR/probe_cpp.cpp"
  PROBE_SO="$TOOLCHAIN_DIR/libprobe_cpp.so"
  cat > "$PROBE_CPP" << 'EOF'
#include <string>
#include <vector>
extern "C" int probe_fn() {
    std::vector<std::string> v = {"nexaforge"};
    return static_cast<int>(v.size());
}
EOF
  if "$REAL_CLANGXX" --target=aarch64-linux-android28 -fPIC -shared -static-libstdc++ \
      -L"$SYSROOT_LIB_DIR" "$PROBE_CPP" -o "$PROBE_SO" >/dev/null 2>&1; then
    if python3 "$SCRIPT_DIR/verify_arm64_elf.py" --allow-4k-align --no-jni-check "$PROBE_SO" 2>/dev/null \
       && ! python3 -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); import verify_arm64_elf as v; info=v.parse_elf64(open('$PROBE_SO','rb').read()); sys.exit(0 if 'libc++_shared.so' not in info['needed'] else 1)"; then
      CPP_LINK_MODE="static"
    fi
  fi
  rm -f "$PROBE_CPP" "$PROBE_SO"
  echo "[TOOLCHAIN] Modo C++ stdlib detectado: $CPP_LINK_MODE"

  SYS_LIB_ARGS="-L$SYSROOT_LIB_DIR"
  STATIC_CXX_FLAG=""
  if [ "$CPP_LINK_MODE" = "static" ]; then
    STATIC_CXX_FLAG="-static-libstdc++"
  elif [ ! -f "$SYSROOT_LIB_DIR/libc++_shared.so" ]; then
    echo "[AVISO] libc++_shared.so não foi encontrada no sysroot; tentando compilar ainda assim."
  fi

  cat > "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang" << EOF
#!/usr/bin/env bash
ARGS=("\$@")
LINKING=true
for a in "\${ARGS[@]}"; do
  case "\$a" in
    -c|-E|-S|-M|-MM|--version|-v) LINKING=false ;;
  esac
done
if [ "\$LINKING" = true ]; then
  exec "$REAL_CLANG" --target=aarch64-linux-android28 -D__ANDROID_API__=28 -fPIC -isystem "$PREFIX_DIR/include" $SYS_LIB_ARGS -Wl,-z,max-page-size=16384 -Wl,--disable-new-dtags "\${ARGS[@]}"
else
  exec "$REAL_CLANG" --target=aarch64-linux-android28 -D__ANDROID_API__=28 -fPIC -isystem "$PREFIX_DIR/include" "\${ARGS[@]}"
fi
EOF

  cat > "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang++" << EOF
#!/usr/bin/env bash
ARGS=("\$@")
LINKING=true
for a in "\${ARGS[@]}"; do
  case "\$a" in
    -c|-E|-S|-M|-MM|--version|-v) LINKING=false ;;
  esac
done
if [ "\$LINKING" = true ]; then
  exec "$REAL_CLANGXX" --target=aarch64-linux-android28 -D__ANDROID_API__=28 -fPIC -isystem "$PREFIX_DIR/include" $SYS_LIB_ARGS $STATIC_CXX_FLAG -Wl,-z,max-page-size=16384 -Wl,--disable-new-dtags "\${ARGS[@]}"
else
  exec "$REAL_CLANGXX" --target=aarch64-linux-android28 -D__ANDROID_API__=28 -fPIC -isystem "$PREFIX_DIR/include" "\${ARGS[@]}"
fi
EOF

  chmod +x \
    "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang" \
    "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang++"
  ln -sf "$REAL_AR" "$TOOLCHAIN_DIR/bin/llvm-ar"
  ln -sf "$REAL_AR" "$TOOLCHAIN_DIR/bin/ar"
  ln -sf "$REAL_RANLIB" "$TOOLCHAIN_DIR/bin/llvm-ranlib"
  ln -sf "$REAL_RANLIB" "$TOOLCHAIN_DIR/bin/ranlib"

  cat > "$TOOLCHAIN_DIR/termux-android-arm64.cmake" << EOF
set(CMAKE_SYSTEM_NAME Android)
set(CMAKE_SYSTEM_VERSION 28)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(CMAKE_ANDROID_ARCH_ABI arm64-v8a)
set(ANDROID TRUE)
set(ANDROID_ABI "arm64-v8a")
set(ANDROID_PLATFORM "android-28")
set(ANDROID_PLATFORM_LEVEL "28")
set(ANDROID_NATIVE_API_LEVEL "28")
set(ANDROID_TOOLCHAIN_ROOT "$TOOLCHAIN_DIR")

set(CMAKE_C_COMPILER "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang")
set(CMAKE_CXX_COMPILER "$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang++")
set(CMAKE_AR "$TOOLCHAIN_DIR/bin/llvm-ar")
set(CMAKE_RANLIB "$TOOLCHAIN_DIR/bin/llvm-ranlib")

set(CMAKE_FIND_ROOT_PATH "$SYSROOT_LIB_DIR" "$PREFIX_DIR/include")
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
set(CMAKE_FIND_ROOT_PATH_MODE_LIBRARY ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_INCLUDE ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_PACKAGE ONLY)
EOF

  export ANDROID_NDK_ROOT="$TOOLCHAIN_DIR"
  export ANDROID_NDK_HOME="$TOOLCHAIN_DIR"
  export CC_aarch64_linux_android="$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang"
  export CXX_aarch64_linux_android="$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang++"
  export AR_aarch64_linux_android="$TOOLCHAIN_DIR/bin/llvm-ar"
  export RANLIB_aarch64_linux_android="$TOOLCHAIN_DIR/bin/llvm-ranlib"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN_DIR/bin/aarch64-linux-android28-clang"

  CMAKE_TOOLCHAIN_ARG="-DCMAKE_TOOLCHAIN_FILE=$TOOLCHAIN_DIR/termux-android-arm64.cmake"
fi

export CARGO_BUILD_TARGET="aarch64-linux-android"
export CARGO_BUILD_JOBS="$JOBS"
export CMAKE_BUILD_PARALLEL_LEVEL="$JOBS"
export MAKEFLAGS="-j$JOBS"

GENERATOR_ARGS=()
if command -v ninja >/dev/null 2>&1; then
  GENERATOR_ARGS=(-G Ninja)
else
  GENERATOR_ARGS=(-G "Unix Makefiles")
fi

echo "[CMAKE] Configurando projeto nativo (jobs=$JOBS)..."
cmake -S "$CPP_SRC_DIR" -B "$BUILD_DIR" \
  "${GENERATOR_ARGS[@]}" \
  "$CMAKE_TOOLCHAIN_ARG" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_POLICY_VERSION_MINIMUM=3.10 \
  -DNEXAFORGE_FETCH_DEPS=OFF \
  -DNEXAFORGE_REQUIRE_SD_CORE=ON \
  "${EXTRA_CMAKE_ARGS[@]}"

echo "[BUILD] Compilando libnexaforge_native.so e libstable_diffusion_core.so (jobs=$JOBS)..."
cmake --build "$BUILD_DIR" \
  --target nexaforge_native stable_diffusion_core \
  --parallel "$JOBS"

SO_NATIVE="$(find "$BUILD_DIR" -name "libnexaforge_native.so" -type f | head -n 1 || true)"
SO_SDCORE="$(find "$BUILD_DIR" -name "libstable_diffusion_core.so" -type f | head -n 1 || true)"

if [ -z "$SO_NATIVE" ] || [ -z "$SO_SDCORE" ]; then
  echo "[ERRO] Falha ao localizar os arquivos .so compilados em $BUILD_DIR."
  exit 1
fi

# Nunca copie libMNN.so para OUT_JNILIBS_DIR porque ela já está em app/src/main/jniLibs/arm64-v8a/libMNN.so
rm -f "$OUT_JNILIBS_DIR/libMNN.so" "$OUT_JNILIBS_DIR/libc++_shared.so"
cp -f "$SO_NATIVE" "$OUT_JNILIBS_DIR/libnexaforge_native.so"
cp -f "$SO_SDCORE" "$OUT_JNILIBS_DIR/libstable_diffusion_core.so"

NEEDS_LIBCPP=false
for lib in "$OUT_JNILIBS_DIR/libnexaforge_native.so" "$OUT_JNILIBS_DIR/libstable_diffusion_core.so"; do
  if python3 -c "import sys; sys.path.insert(0, '$SCRIPT_DIR'); import verify_arm64_elf as v; sys.exit(0 if 'libc++_shared.so' in v.parse_elf64(open('$lib','rb').read())['needed'] else 1)"; then
    NEEDS_LIBCPP=true
    break
  fi
done

if [ "$NEEDS_LIBCPP" = true ]; then
  LIBCPP_CANDIDATE=""
  for cand in "$SYSROOT_LIB_DIR/libc++_shared.so" "$PREFIX_DIR/aarch64-linux-android/lib/libc++_shared.so" "$PREFIX_DIR/lib/libc++_shared.so"; do
    if [ -f "$cand" ]; then
      LIBCPP_CANDIDATE="$cand"
      break
    fi
  done
  if [ -z "$LIBCPP_CANDIDATE" ]; then
    echo "[ERRO] As bibliotecas geradas exigem libc++_shared.so em DT_NEEDED, mas libc++_shared.so não foi encontrada."
    exit 1
  fi
  cp -f "$LIBCPP_CANDIDATE" "$OUT_JNILIBS_DIR/libc++_shared.so"
  echo "[INFO] Copiada libc++_shared.so para $OUT_JNILIBS_DIR porque foi referenciada em DT_NEEDED."
fi

echo ""
echo "--- Validação rigorosa ELF64 ARM64 ---"
python3 "$SCRIPT_DIR/verify_arm64_elf.py" \
  "$OUT_JNILIBS_DIR/libnexaforge_native.so" \
  "$OUT_JNILIBS_DIR/libstable_diffusion_core.so"

if [ -f "$OUT_JNILIBS_DIR/libc++_shared.so" ]; then
  python3 "$SCRIPT_DIR/verify_arm64_elf.py" --allow-4k-align --no-jni-check \
    "$OUT_JNILIBS_DIR/libc++_shared.so"
fi

echo ""
echo "[SUCESSO] Bibliotecas ARM64 nativas prontas e validadas em: $OUT_JNILIBS_DIR"
ls -lh "$OUT_JNILIBS_DIR"
