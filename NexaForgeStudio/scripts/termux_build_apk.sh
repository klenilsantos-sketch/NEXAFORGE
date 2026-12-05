#!/usr/bin/env bash
set -euo pipefail

# Compila e valida o APK do NexaForge Studio diretamente no Termux ARM64 (SM-A175F).
# Usa aapt2 nativo do Termux e as bibliotecas .so pré-compiladas por termux_build_native.sh.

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

chmod +x "$PROJECT_ROOT/gradlew" "$SCRIPT_DIR"/*.sh "$SCRIPT_DIR"/*.py 2>/dev/null || true

BUILD_TYPE="debug"
OFFLINE_ARGS=()
SKIP_NATIVE=false
CLEAN_FIRST=false
IN_PROCESS_COMPILER=false

for arg in "$@"; do
  case "$arg" in
    --release) BUILD_TYPE="release" ;;
    --debug) BUILD_TYPE="debug" ;;
    --offline) OFFLINE_ARGS+=(--offline) ;;
    --skip-native) SKIP_NATIVE=true ;;
    --clean) CLEAN_FIRST=true ;;
    --in-process) IN_PROCESS_COMPILER=true ;;
    *)
      echo "Uso: $0 [--debug|--release] [--offline] [--skip-native] [--clean] [--in-process]"
      exit 2
      ;;
  esac
done

# 1. Configurar JAVA_HOME (prioriza OpenJDK 21 do Termux)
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
if [ -n "${JAVA_HOME:-}" ] && [ -d "$JAVA_HOME/bin" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

if ! command -v java >/dev/null 2>&1; then
  echo "[ERRO] java não encontrado. Execute ./scripts/termux_setup_env.sh ou: pkg install -y openjdk-21"
  exit 1
fi

# 2. Configurar ANDROID_HOME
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
if [ -z "${ANDROID_HOME:-}" ] || [ ! -d "$ANDROID_HOME" ]; then
  echo "[ERRO] ANDROID_HOME não encontrado. Configure ANDROID_HOME ou execute ./scripts/termux_setup_env.sh."
  exit 1
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"

if [ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]; then
  echo "[ERRO] Plataforma Android 35 ausente em $ANDROID_HOME/platforms/android-35/android.jar."
  echo "Execute ./scripts/termux_setup_env.sh para baixar apenas os componentes gratuitos do Android SDK 35."
  exit 1
fi

# Garantir local.properties alinhado ao SDK do aparelho
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$PROJECT_ROOT/local.properties"

# 3. Localizar e testar aapt2 nativo ARM64 (indispensável no Termux porque o aapt2 do Maven é x86_64)
AAPT2_BIN=""
for cand in "${PREFIX:-}/bin/aapt2" "$(command -v aapt2 2>/dev/null || true)"; do
  if [ -n "$cand" ] && [ -x "$cand" ]; then
    AAPT2_BIN="$cand"
    break
  fi
done
if [ -z "$AAPT2_BIN" ]; then
  echo "[ERRO] aapt2 nativo ARM64 não encontrado."
  echo "Instale com: pkg install -y aapt2"
  exit 1
fi
if ! "$AAPT2_BIN" version >/dev/null 2>&1; then
  echo "[ERRO] Falha ao executar $AAPT2_BIN. Verifique se é o pacote nativo Termux ARM64 (pkg install -y aapt2)."
  exit 1
fi

# 4. Garantir bibliotecas nativas ARM64 compiladas
PREBUILT_ARM64_DIR="$PROJECT_ROOT/app/build/termux-jniLibs/arm64-v8a"
if [ "$SKIP_NATIVE" = false ]; then
  if [ ! -f "$PREBUILT_ARM64_DIR/libnexaforge_native.so" ] || \
     [ ! -f "$PREBUILT_ARM64_DIR/libstable_diffusion_core.so" ]; then
    echo "[NATIVO] Bibliotecas ARM64 pré-compiladas não encontradas; executando termux_build_native.sh..."
    chmod +x "$PROJECT_ROOT/scripts/termux_build_native.sh"
    "$PROJECT_ROOT/scripts/termux_build_native.sh"
  fi
fi

# Nunca permitir cópia duplicada de libMNN.so
rm -f "$PREBUILT_ARM64_DIR/libMNN.so"

GRADLE_TASK="assembleDebug"
if [ "$BUILD_TYPE" = "release" ]; then
  GRADLE_TASK="assembleRelease"
fi

GRADLE_TASKS=()
if [ "$CLEAN_FIRST" = true ]; then
  GRADLE_TASKS+=("clean")
fi
GRADLE_TASKS+=("$GRADLE_TASK")

EXTRA_GRADLE_FLAGS=(
  "-PnexaforgeUsePrebuiltNative=true"
  "-PnexaforgePrebuiltJniLibsDir=$PROJECT_ROOT/app/build/termux-jniLibs"
  "-Pandroid.aapt2FromMavenOverride=$AAPT2_BIN"
  "--no-daemon"
  "--max-workers=1"
  "-Dorg.gradle.parallel=false"
  "-Dorg.gradle.workers.max=1"
  "--continue"
  "--console=plain"
  "-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -XX:+HeapDumpOnOutOfMemoryError -Dfile.encoding=UTF-8"
  "-Dkotlin.daemon.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=384m"
)

if [ "$IN_PROCESS_COMPILER" = true ]; then
  EXTRA_GRADLE_FLAGS+=("-Dkotlin.compiler.execution.strategy=in-process")
fi

chmod +x "$PROJECT_ROOT/gradlew"

echo "============================================================"
echo " NexaForge Studio — Build Gradle ARM64 ($BUILD_TYPE)"
echo "============================================================"
echo "JAVA_HOME:    ${JAVA_HOME:-$(command -v java)}"
echo "ANDROID_HOME: $ANDROID_HOME"
echo "aapt2:        $AAPT2_BIN"
echo "jniLibs pré:  $PREBUILT_ARM64_DIR"
echo "In-process:   $IN_PROCESS_COMPILER"
echo "Log de saída: $PROJECT_ROOT/build.log"
echo "============================================================"

set +e
./gradlew "${GRADLE_TASKS[@]}" \
  "${OFFLINE_ARGS[@]}" \
  "${EXTRA_GRADLE_FLAGS[@]}" \
  2>&1 | tee "$PROJECT_ROOT/build.log"
GRADLE_STATUS="${PIPESTATUS[0]}"
set -e

if [ "$GRADLE_STATUS" -ne 0 ]; then
  echo ""
  echo "[ERRO] Gradle falhou (código $GRADLE_STATUS). Primeiros erros registrados:"
  grep -E '^(e: |.*error:|FAILURE:|What went wrong:|\* Exception)' "$PROJECT_ROOT/build.log" | head -n 40 || true
  if [ "$IN_PROCESS_COMPILER" = false ]; then
    echo ""
    echo "[DICA] Se houve falta de memória RAM (~4 GB no SM-A175F), tente novamente com --in-process:"
    echo "       ./scripts/termux_build_apk.sh --$BUILD_TYPE --skip-native --in-process"
  fi
  exit "$GRADLE_STATUS"
fi

APK_PATH="$(find "$PROJECT_ROOT/app/build/outputs/apk/$BUILD_TYPE" -name "*.apk" -type f | head -n 1 || true)"
if [ -z "$APK_PATH" ]; then
  echo "[ERRO] Build concluiu mas nenhum .apk foi encontrado em app/build/outputs/apk/$BUILD_TYPE."
  exit 1
fi

echo ""
echo "--- Validação ELF64 ARM64 e conteúdo do APK ---"
python3 "$SCRIPT_DIR/verify_arm64_elf.py" --apk "$APK_PATH"

if command -v apksigner >/dev/null 2>&1; then
  echo ""
  echo "--- Verificando assinatura do APK ---"
  apksigner verify --print-certs "$APK_PATH" || true
fi

echo ""
echo "[SUCESSO] APK pronto e validado para instalação no SM-A175F:"
echo "  $APK_PATH"
