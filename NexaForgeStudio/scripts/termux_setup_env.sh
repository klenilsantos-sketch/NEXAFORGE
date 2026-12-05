#!/usr/bin/env bash
set -euo pipefail

# Configura automaticamente e de forma idempotente o ambiente gratuito no Termux ARM64
# (Samsung SM-A175F / Android 16) para compilar C++/Rust nativos e gerar o APK Android.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    echo "[ERRO] O projeto está em armazenamento compartilhado ($PROJECT_ROOT), onde Android bloqueia execução (noexec) e symlinks."
    echo "Extraia o ZIP do GitHub dentro da home do Termux (\$HOME):"
    echo "  mkdir -p ~/NexaForge && unzip ~/storage/downloads/<arquivo>.zip -d ~/NexaForge"
    exit 1
    ;;
esac

SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk}"
CMDLINE_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

echo "============================================================"
echo " NexaForge Studio — Setup Gratuito Termux ARM64"
echo "============================================================"

if command -v pkg >/dev/null 2>&1; then
  echo "[1/5] Instalando pacotes gratuitos do Termux..."
  pkg update -y
  if ! pkg install -y openjdk-21; then
    echo "[AVISO] openjdk-21 indisponível neste espelho; instalando openjdk-17..."
    pkg install -y openjdk-17
  fi
  pkg install -y \
    aapt2 \
    clang \
    cmake \
    ninja \
    make \
    rust \
    ndk-sysroot \
    git \
    python \
    unzip \
    zip \
    binutils \
    curl \
    wget
  pkg install -y ndk-multilib >/dev/null 2>&1 || true
else
  echo "[AVISO] Gerenciador 'pkg' não encontrado; pulando instalação de pacotes Termux."
fi

for cand in \
  "${JAVA_HOME:-}" \
  "/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk" \
  "${PREFIX:-}/lib/jvm/java-21-openjdk" \
  "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk" \
  "${PREFIX:-}/lib/jvm/java-17-openjdk"; do
  if [ -n "$cand" ] && [ -x "$cand/bin/java" ]; then
    export JAVA_HOME="$cand"
    export PATH="$JAVA_HOME/bin:$PATH"
    break
  fi
done

echo "[2/5] Verificando Android SDK 35 em $SDK_DIR..."
mkdir -p "$SDK_DIR"

SDKMANAGER_BIN=""
for cand in \
  "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" \
  "$SDK_DIR/cmdline-tools/bin/sdkmanager" \
  "$SDK_DIR/tools/bin/sdkmanager"; do
  if [ -x "$cand" ]; then
    SDKMANAGER_BIN="$cand"
    break
  fi
done

if [ -z "$SDKMANAGER_BIN" ]; then
  echo "[SDK] Baixando Android Command-line Tools oficial e gratuito..."
  TMP_ZIP="$(mktemp -t cmdlinetools.XXXXXX.zip)"
  TMP_UNZIP="$(mktemp -d -t cmdlinetools_extract.XXXXXX)"
  curl -fsSL "$CMDLINE_URL" -o "$TMP_ZIP"
  unzip -q -o "$TMP_ZIP" -d "$TMP_UNZIP"
  mkdir -p "$SDK_DIR/cmdline-tools"
  rm -rf "$SDK_DIR/cmdline-tools/latest"
  if [ -d "$TMP_UNZIP/cmdline-tools" ]; then
    mv "$TMP_UNZIP/cmdline-tools" "$SDK_DIR/cmdline-tools/latest"
  else
    mv "$TMP_UNZIP" "$SDK_DIR/cmdline-tools/latest"
  fi
  rm -rf "$TMP_ZIP" "$TMP_UNZIP"
  SDKMANAGER_BIN="$SDK_DIR/cmdline-tools/latest/bin/sdkmanager"
fi

if [ ! -f "$SDK_DIR/platforms/android-35/android.jar" ] || [ ! -d "$SDK_DIR/build-tools/35.0.0" ]; then
  echo "[3/5] Instalando platform-tools, platforms;android-35 e build-tools;35.0.0..."
  export JAVA_OPTS="${JAVA_OPTS:-} --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED --add-opens=java.base/java.lang.invoke=ALL-UNNAMED --add-opens=java.xml/com.sun.org.apache.xerces.internal.jaxp=ALL-UNNAMED"
  yes | "$SDKMANAGER_BIN" --sdk_root="$SDK_DIR" --licenses >/dev/null 2>&1 || true
  "$SDKMANAGER_BIN" --sdk_root="$SDK_DIR" \
    "platform-tools" \
    "platforms;android-35" \
    "build-tools;35.0.0"
else
  echo "[3/5] Android SDK 35 já instalado em $SDK_DIR."
fi

export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
printf 'sdk.dir=%s\n' "$SDK_DIR" > "$PROJECT_ROOT/local.properties"

echo "[4/5] Configurando override ARM64 de aapt2 em ~/.gradle/gradle.properties..."
AAPT2_BIN="$(command -v aapt2 2>/dev/null || echo "${PREFIX:-/data/data/com.termux/files/usr}/bin/aapt2")"
if [ -x "$AAPT2_BIN" ]; then
  mkdir -p "$HOME/.gradle"
  python3 - "$HOME/.gradle/gradle.properties" "$AAPT2_BIN" << 'PY'
import pathlib, re, sys
gp = pathlib.Path(sys.argv[1])
aapt2 = sys.argv[2]
block = (
    "# BEGIN NEXAFORGE TERMUX\n"
    f"android.aapt2FromMavenOverride={aapt2}\n"
    "# END NEXAFORGE TERMUX\n"
)
text = gp.read_text(encoding="utf-8") if gp.exists() else ""
text = re.sub(r"# BEGIN NEXAFORGE TERMUX.*?# END NEXAFORGE TERMUX\n?", "", text, flags=re.S)
if text and not text.endswith("\n"):
    text += "\n"
gp.write_text(text + block, encoding="utf-8")
PY
fi

echo "[5/5] Aplicando permissões executáveis e executando diagnóstico..."
chmod +x \
  "$PROJECT_ROOT/gradlew" \
  "$SCRIPT_DIR/fetch_native_deps.sh" \
  "$SCRIPT_DIR/termux_build_native.sh" \
  "$SCRIPT_DIR/termux_build_apk.sh" \
  "$SCRIPT_DIR/termux_check_env.sh" \
  "$SCRIPT_DIR/termux_setup_env.sh" \
  "$SCRIPT_DIR/verify_arm64_elf.py"

"$SCRIPT_DIR/termux_check_env.sh"

echo ""
echo "Próximos passos:"
echo "  1. ./scripts/fetch_native_deps.sh"
echo "  2. ./scripts/termux_build_native.sh --skip-fetch"
echo "  3. ./scripts/termux_build_apk.sh --debug"
