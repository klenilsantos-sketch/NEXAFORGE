#!/usr/bin/env bash
set -euo pipefail

# Passos 5, 6, 7 e 8: Compila Kotlin/Compose + integra JNI/C++/Rust ARM64 com Gradle
# (1 trabalhador, compilacao sequencial, paralelismo desativado, memoria controlada),
# gera o APK Debug assinado e valida arquitetura, bibliotecas, simbolos e assinatura.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    echo "[ERRO] O projeto esta em armazenamento compartilhado ($PROJECT_ROOT), onde o Android bloqueia execucao (noexec) e symlinks."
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
USE_DAEMON=false

for arg in "$@"; do
  case "$arg" in
    --release) BUILD_TYPE="release" ;;
    --debug) BUILD_TYPE="debug" ;;
    --offline) OFFLINE_ARGS+=(--offline) ;;
    --skip-native) SKIP_NATIVE=true ;;
    --clean) CLEAN_FIRST=true ;;
    --in-process) IN_PROCESS_COMPILER=true ;;
    --daemon) USE_DAEMON=true ;;
    *)
      echo "Uso: $0 [--debug|--release] [--offline] [--skip-native] [--clean] [--in-process] [--daemon]"
      exit 2
      ;;
  esac
done

PREFIX_DIR="${PREFIX:-/data/data/com.termux/files/usr}"

# 1. Configurar JAVA_HOME (prioriza OpenJDK 21 do Termux, fallback OpenJDK 17)
if [ -z "${JAVA_HOME:-}" ]; then
  for cand in \
    "$PREFIX_DIR/lib/jvm/java-21-openjdk" \
    "/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk" \
    "$PREFIX_DIR/lib/jvm/java-17-openjdk" \
    "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk"; do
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
  echo "[ERRO] java nao encontrado. Execute: bash scripts/termux_setup_env.sh"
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
  echo "[ERRO] ANDROID_HOME nao encontrado. Execute: bash scripts/termux_setup_env.sh"
  exit 1
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"

if [ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]; then
  echo "[ERRO] Plataforma Android 35 ausente em $ANDROID_HOME/platforms/android-35/android.jar."
  echo "Execute: bash scripts/termux_setup_env.sh"
  exit 1
fi

printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$PROJECT_ROOT/local.properties"

# 3. Localizar e validar aapt2 nativo ARM64 (indispensavel no Termux porque o aapt2 do Maven e x86_64)
AAPT2_BIN=""
for cand in "$PREFIX_DIR/bin/aapt2" "$(command -v aapt2 2>/dev/null || true)"; do
  if [ -n "$cand" ] && [ -x "$cand" ]; then
    AAPT2_BIN="$cand"
    break
  fi
done
if [ -z "$AAPT2_BIN" ]; then
  echo "[ERRO] aapt2 nativo ARM64 nao encontrado. Instale com: pkg install -y aapt2"
  exit 1
fi
if ! "$AAPT2_BIN" version >/dev/null 2>&1; then
  echo "[ERRO] Falha ao executar $AAPT2_BIN (verifique o pacote nativo Termux: pkg install -y aapt2)."
  exit 1
fi

# 4. Garantir bibliotecas nativas ARM64 compiladas (reaproveita .so ja validas se existirem)
PREBUILT_ARM64_DIR="$PROJECT_ROOT/app/build/termux-jniLibs/arm64-v8a"
if [ "$SKIP_NATIVE" = false ]; then
  bash "$SCRIPT_DIR/termux_build_native.sh" --skip-fetch
fi

if [ ! -f "$PREBUILT_ARM64_DIR/libnexaforge_native.so" ] || \
   [ ! -f "$PREBUILT_ARM64_DIR/libstable_diffusion_core.so" ]; then
  echo "[ERRO] Bibliotecas ARM64 nativas nao encontradas em $PREBUILT_ARM64_DIR."
  echo "Execute: bash scripts/termux_build_native.sh"
  exit 1
fi

# Nunca permitir copia duplicada de libMNN.so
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
  "--max-workers=1"
  "-Dorg.gradle.parallel=false"
  "-Dorg.gradle.workers.max=1"
  "-Dorg.gradle.configureondemand=false"
  "-Dorg.gradle.caching=true"
  "-Dorg.gradle.vfs.watch=false"
  "-Dkotlin.incremental=true"
  "-Dksp.incremental=true"
  "-Dksp.incremental.log=false"
  "--continue"
  "--console=plain"
  "-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -XX:+HeapDumpOnOutOfMemoryError -Dfile.encoding=UTF-8"
  "-Dkotlin.daemon.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=384m"
)

if [ "$USE_DAEMON" = false ]; then
  EXTRA_GRADLE_FLAGS+=("--no-daemon")
fi

if [ -n "${JAVA_HOME:-}" ]; then
  EXTRA_GRADLE_FLAGS+=("-Dorg.gradle.java.home=$JAVA_HOME")
fi

if [ "$IN_PROCESS_COMPILER" = true ]; then
  EXTRA_GRADLE_FLAGS+=("-Dkotlin.compiler.execution.strategy=in-process")
fi

echo "============================================================"
echo " NexaForge Studio — Build Gradle ARM64 ($BUILD_TYPE)"
echo "============================================================"
echo "Perfil:       sequencial | 1 worker | cache incremental"
echo "JAVA_HOME:    ${JAVA_HOME:-$(command -v java)}"
echo "ANDROID_HOME: $ANDROID_HOME"
echo "aapt2:        $AAPT2_BIN"
echo "jniLibs pre:  $PREBUILT_ARM64_DIR"
echo "In-process:   $IN_PROCESS_COMPILER"
echo "Log de saida: $PROJECT_ROOT/build.log"
echo "============================================================"

set +e
env -u LD_LIBRARY_PATH ./gradlew "${GRADLE_TASKS[@]}" \
  "${OFFLINE_ARGS[@]}" \
  "${EXTRA_GRADLE_FLAGS[@]}" \
  2>&1 | tee "$PROJECT_ROOT/build.log"
GRADLE_STATUS="${PIPESTATUS[0]}"
set -e

if [ "$GRADLE_STATUS" -ne 0 ]; then
  echo ""
  echo "[ERRO] Gradle falhou (codigo $GRADLE_STATUS). Primeiros erros registrados:"
  grep -E '^(e: |.*error:|FAILURE:|What went wrong:|\* Exception)' "$PROJECT_ROOT/build.log" | head -n 40 || true
  if [ "$IN_PROCESS_COMPILER" = false ]; then
    echo ""
    echo "[DICA] Se houve falta de memoria RAM, tente novamente reaproveitando o cache com --in-process:"
    echo "       bash scripts/termux_build_apk.sh --$BUILD_TYPE --skip-native --in-process"
  fi
  exit "$GRADLE_STATUS"
fi

APK_PATH="$(find "$PROJECT_ROOT/app/build/outputs/apk/$BUILD_TYPE" -name "*.apk" -type f | head -n 1 || true)"
if [ -z "$APK_PATH" ]; then
  echo "[ERRO] Build concluiu mas nenhum .apk foi encontrado em app/build/outputs/apk/$BUILD_TYPE."
  exit 1
fi

echo ""
echo "--- Passo 8: Verificacao de arquitetura ELF64 ARM64, bibliotecas e dependencias ---"
python3 "$SCRIPT_DIR/verify_arm64_elf.py" --apk "$APK_PATH"

APKSIGNER_BIN=""
for cand in "$PREFIX_DIR/bin/apksigner" "$(command -v apksigner 2>/dev/null || true)"; do
  if [ -n "$cand" ] && [ -x "$cand" ]; then
    APKSIGNER_BIN="$cand"
    break
  fi
done

if [ -n "$APKSIGNER_BIN" ]; then
  echo ""
  echo "--- Verificando assinatura do APK ($APKSIGNER_BIN) ---"
  "$APKSIGNER_BIN" verify --verbose --print-certs "$APK_PATH"
else
  echo "[AVISO] apksigner nao encontrado no PATH; instale opcionalmente com 'pkg install -y apksigner'."
fi

echo ""
echo "[SUCESSO] APK assinado e validado:"
echo "  $APK_PATH"
