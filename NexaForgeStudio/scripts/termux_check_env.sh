#!/usr/bin/env bash
set -euo pipefail

# Diagnóstico completo do ambiente Termux ARM64 (Samsung SM-A175F / Android 16)
# para compilação nativa e empacotamento do APK NexaForge Studio.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

FAIL_COUNT=0
WARN_COUNT=0
MISSING_PKGS=()

add_pkg() {
  local pkg="$1"
  local item
  for item in "${MISSING_PKGS[@]:-}"; do
    if [ "$item" = "$pkg" ]; then
      return 0
    fi
  done
  MISSING_PKGS+=("$pkg")
}

ok()   { echo "[OK]    $*"; }
warn() { echo "[AVISO] $*"; WARN_COUNT=$((WARN_COUNT + 1)); }
fail() { echo "[ERRO]  $*"; FAIL_COUNT=$((FAIL_COUNT + 1)); }

echo "============================================================"
echo " NexaForge Studio — Diagnóstico de Ambiente Termux ARM64"
echo "============================================================"
echo "Diretório do projeto: $PROJECT_ROOT"
echo "Arquitetura kernel:   $(uname -m)"

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    fail "Diretório atual está em armazenamento compartilhado ($PROJECT_ROOT); extraia o ZIP em \$HOME (ex.: ~/NexaForge)."
    ;;
  *)
    ok "Localização do projeto compatível com permissões executáveis ($PROJECT_ROOT)."
    ;;
esac

if [ "$(uname -m)" != "aarch64" ]; then
  warn "Arquitetura atual ($(uname -m)) não é aarch64."
else
  ok "Arquitetura ARM64 (aarch64) confirmada."
fi

if command -v getprop >/dev/null 2>&1; then
  MODEL="$(getprop ro.product.model 2>/dev/null || echo desconhecido)"
  SDK_VER="$(getprop ro.build.version.sdk 2>/dev/null || echo desconhecido)"
  REL_VER="$(getprop ro.build.version.release 2>/dev/null || echo desconhecido)"
  echo "Dispositivo:          $MODEL (Android $REL_VER / API $SDK_VER)"
fi

if command -v free >/dev/null 2>&1; then
  echo "Memória RAM:"
  free -h | sed 's/^/  /'
elif [ -r /proc/meminfo ]; then
  awk '/MemTotal|MemAvailable/ {printf "  %-14s %.0f MB\n", $1, $2/1024}' /proc/meminfo
fi

if [ -r /proc/meminfo ]; then
  MEM_TOTAL_MB="$(awk '/MemTotal/ {printf "%.0f", $2/1024}' /proc/meminfo)"
  if [ -n "$MEM_TOTAL_MB" ] && [ "$MEM_TOTAL_MB" -le 4600 ]; then
    warn "RAM física de ~${MEM_TOTAL_MB} MB: use builds sequenciais (--max-workers=1, NEXAFORGE_NATIVE_JOBS=2 ou --in-process)."
  fi
fi

echo "Espaço livre em disco:"
df -h "$PROJECT_ROOT" | sed 's/^/  /'

echo ""
echo "--- 1. Java / JDK ---"
if [ -z "${JAVA_HOME:-}" ]; then
  for cand in \
    "/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk" \
    "${PREFIX:-}/lib/jvm/java-21-openjdk" \
    "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk" \
    "${PREFIX:-}/lib/jvm/java-17-openjdk"; do
    if [ -n "$cand" ] && [ -x "$cand/bin/java" ]; then
      export JAVA_HOME="$cand"
      break
    fi
  done
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

if command -v java >/dev/null 2>&1; then
  JAVA_VER_LINE="$(java -version 2>&1 | head -n 1)"
  ok "java encontrado: $(command -v java) ($JAVA_VER_LINE)"
else
  fail "java não encontrado. Instale openjdk-21."
  add_pkg "openjdk-21"
fi

echo ""
echo "--- 2. Android SDK, aapt2 e apksigner ---"
if [ -z "${ANDROID_HOME:-}" ]; then
  for cand in \
    "/data/data/com.termux/files/home/android-sdk" \
    "$HOME/android-sdk" \
    "${ANDROID_SDK_ROOT:-}"; do
    if [ -n "$cand" ] && [ -d "$cand" ]; then
      export ANDROID_HOME="$cand"
      break
    fi
  done
fi

if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME" ]; then
  ok "ANDROID_HOME: $ANDROID_HOME"
  if [ -f "$ANDROID_HOME/platforms/android-35/android.jar" ]; then
    ok "Plataforma android-35 encontrada."
  else
    fail "Plataforma android-35 ausente em $ANDROID_HOME/platforms/android-35/android.jar (rode ./scripts/termux_setup_env.sh)."
  fi
  if [ -d "$ANDROID_HOME/build-tools/35.0.0" ]; then
    ok "Build Tools 35.0.0 encontrado."
  else
    warn "Build Tools 35.0.0 ausente em $ANDROID_HOME/build-tools/35.0.0 (rode ./scripts/termux_setup_env.sh)."
  fi
  ZIPALIGN_BIN="$(find "$ANDROID_HOME" -maxdepth 3 -name zipalign -type f 2>/dev/null | head -n 1 || true)"
  if [ -n "$ZIPALIGN_BIN" ] || command -v zipalign >/dev/null 2>&1; then
    ok "zipalign disponível: ${ZIPALIGN_BIN:-$(command -v zipalign)}"
  else
    warn "zipalign não encontrado no ANDROID_HOME."
  fi
else
  fail "ANDROID_HOME não encontrado (esperado em ~/android-sdk; rode ./scripts/termux_setup_env.sh)."
fi

AAPT2_BIN=""
for cand in "${PREFIX:-}/bin/aapt2" "$(command -v aapt2 2>/dev/null || true)"; do
  if [ -n "$cand" ] && [ -x "$cand" ]; then
    AAPT2_BIN="$cand"
    break
  fi
done
if [ -n "$AAPT2_BIN" ]; then
  if AAPT2_OUT="$("$AAPT2_BIN" version 2>&1)"; then
    ok "aapt2 nativo ARM64 funcional: $AAPT2_BIN ($AAPT2_OUT)"
  else
    fail "aapt2 encontrado em $AAPT2_BIN, mas falhou ao executar (provável binário x86_64): $AAPT2_OUT"
    add_pkg "aapt2"
  fi
else
  fail "aapt2 nativo ARM64 não encontrado (obrigatório porque o aapt2 do Maven/AGP é x86_64)."
  add_pkg "aapt2"
fi

if command -v apksigner >/dev/null 2>&1; then
  ok "apksigner encontrado: $(command -v apksigner)"
else
  warn "apksigner não encontrado no PATH (recomendado para verificar assinatura do APK)."
  add_pkg "apksigner"
fi

echo ""
echo "--- 3. Toolchain C/C++ e Rust (ARM64) ---"
for tool_pkg in \
  "git:git" \
  "python3:python" \
  "clang:clang" \
  "clang++:clang" \
  "cmake:cmake" \
  "ninja:ninja" \
  "make:make" \
  "cargo:rust" \
  "rustc:rust" \
  "unzip:unzip" \
  "zip:zip"; do
  cmd="${tool_pkg%%:*}"
  pkg="${tool_pkg##*:}"
  if command -v "$cmd" >/dev/null 2>&1; then
    ok "$cmd: $(command -v "$cmd")"
  else
    fail "$cmd ausente."
    add_pkg "$pkg"
  fi
done

if command -v cmake >/dev/null 2>&1; then
  ok "Versão CMake: $(cmake --version | head -n 1)"
fi

if command -v readelf >/dev/null 2>&1 || command -v llvm-readelf >/dev/null 2>&1; then
  ok "Inspetor ELF disponível ($(command -v llvm-readelf || command -v readelf))."
else
  warn "readelf/llvm-readelf ausente (opcional; verify_arm64_elf.py já faz validação ELF pura em Python)."
  add_pkg "binutils"
fi

if command -v rustc >/dev/null 2>&1; then
  RUST_VER="$(rustc --version)"
  if rustc --print target-list 2>/dev/null | grep -qx "aarch64-linux-android"; then
    ok "rustc suporta target aarch64-linux-android ($RUST_VER)"
  else
    fail "rustc instalado ($RUST_VER), mas sem target aarch64-linux-android."
  fi
fi

# Verificar NDK ARM64 ou ndk-sysroot do Termux
ARM64_NDK_FOUND=""
for cand in "${ANDROID_NDK_ROOT:-}" "${ANDROID_NDK_HOME:-}" "${ANDROID_HOME:-}"/ndk/* "$HOME"/android-ndk*; do
  if [ -n "$cand" ] && [ -f "$cand/build/cmake/android.toolchain.cmake" ]; then
    CLANG_PROBE="$(find "$cand/toolchains/llvm/prebuilt" -maxdepth 3 -name "aarch64-linux-android28-clang" 2>/dev/null | head -n 1 || true)"
    if [ -n "$CLANG_PROBE" ] && "$CLANG_PROBE" --version >/dev/null 2>&1; then
      ARM64_NDK_FOUND="$cand"
      break
    fi
  fi
done

if [ -n "$ARM64_NDK_FOUND" ]; then
  ok "Android NDK executável em ARM64 detectado: $ARM64_NDK_FOUND"
else
  warn "Nenhum Android NDK nativo ARM64 detectado em \$ANDROID_HOME/ndk (normal no Termux; usando clang + ndk-sysroot)."
  if [ -f "${PREFIX:-/data/data/com.termux/files/usr}/include/android/log.h" ] && \
     [ -f "${PREFIX:-/data/data/com.termux/files/usr}/include/jni.h" ]; then
    ok "Termux ndk-sysroot presente (android/log.h e jni.h encontrados)."
  else
    fail "Termux ndk-sysroot ausente (necessário para android/log.h, jni.h, liblog.so e libandroid.so)."
    add_pkg "ndk-sysroot"
  fi
fi

echo ""
echo "--- 4. Assets, Bibliotecas e Dependências Nativas do Projeto ---"
if [ -f "app/src/main/jniLibs/arm64-v8a/libMNN.so" ]; then
  if command -v python3 >/dev/null 2>&1 && [ -f "$SCRIPT_DIR/verify_arm64_elf.py" ]; then
    if python3 "$SCRIPT_DIR/verify_arm64_elf.py" --no-jni-check "app/src/main/jniLibs/arm64-v8a/libMNN.so" >/dev/null; then
      SIZE_MNN="$(wc -c < app/src/main/jniLibs/arm64-v8a/libMNN.so | tr -d ' ')"
      ok "libMNN.so validada (ELF64 AArch64, 16 KB align, ${SIZE_MNN} bytes)."
    else
      fail "app/src/main/jniLibs/arm64-v8a/libMNN.so falhou na validação ELF64 ARM64."
    fi
  else
    SIZE_MNN="$(wc -c < app/src/main/jniLibs/arm64-v8a/libMNN.so | tr -d ' ')"
    ok "libMNN.so presente (${SIZE_MNN} bytes)."
  fi
else
  fail "app/src/main/jniLibs/arm64-v8a/libMNN.so ausente."
fi

for tok in "app/src/main/assets/mnn_sd15_tokenizer/tokenizer.json" "app/src/main/assets/mnn_sd15_tokenizer/tokenizer.mtok"; do
  if [ -f "$tok" ]; then
    ok "Tokenizer presente: $tok"
  else
    fail "Tokenizer ausente: $tok"
  fi
done

MISSING_TP=0
for dep in cpp-httplib json stb xtl xsimd xtensor xtensor-blas mnn tokenizers-cpp; do
  if [ ! -d "app/src/main/cpp/third_party/$dep" ]; then
    MISSING_TP=$((MISSING_TP + 1))
  fi
done
if [ "$MISSING_TP" -eq 0 ]; then
  ok "Todas as 9 dependências C++ em third_party já estão baixadas."
  if [ ! -f "app/src/main/cpp/third_party/stb/stb_image_resize2.h" ] && \
     [ ! -f "app/src/main/cpp/third_party/stb/deprecated/stb_image_resize2.h" ]; then
    fail "third_party/stb sem stb_image_resize2.h — execute ./scripts/fetch_native_deps.sh --force-repin."
  fi
  if [ -f "app/src/main/cpp/third_party/xtensor/include/xtensor/xexpression_traits.hpp" ] && \
     ! grep -q "defined(__clang__)" "app/src/main/cpp/third_party/xtensor/include/xtensor/xexpression_traits.hpp"; then
    warn "xtensor sem patch Clang — execute ./scripts/fetch_native_deps.sh para aplicar automaticamente."
  fi
else
  warn "$MISSING_TP dependências de app/src/main/cpp/third_party ainda faltam — execute ./scripts/fetch_native_deps.sh."
fi

echo ""
echo "============================================================"
if [ "${#MISSING_PKGS[@]}" -gt 0 ]; then
  echo "Pacotes Termux recomendados/necessários:"
  echo "  pkg update -y && pkg install -y ${MISSING_PKGS[*]}"
  echo ""
fi

if [ "$FAIL_COUNT" -gt 0 ]; then
  echo "Resultado: $FAIL_COUNT erro(s) crítico(s), $WARN_COUNT aviso(s)."
  exit 1
else
  echo "Resultado: Ambiente pronto para build Termux ARM64 ($WARN_COUNT aviso(s))."
  exit 0
fi
