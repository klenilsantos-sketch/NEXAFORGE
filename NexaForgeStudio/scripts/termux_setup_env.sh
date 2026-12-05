#!/usr/bin/env bash
set -euo pipefail

# Passos 1 e 2: Prepara o ambiente Termux ARM64 e instala apenas o que estiver ausente,
# reutilizando pacotes, SDK e caches ja baixados (idempotente).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

REFRESH_PKG=false
for arg in "$@"; do
  case "$arg" in
    --refresh-pkg) REFRESH_PKG=true ;;
    *)
      echo "Uso: $0 [--refresh-pkg]"
      exit 2
      ;;
  esac
done

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    echo "[ERRO] O projeto esta em armazenamento compartilhado ($PROJECT_ROOT), onde o Android bloqueia execucao (noexec) e symlinks."
    echo "Extraia o ZIP do GitHub dentro da home do Termux (\$HOME):"
    echo "  mkdir -p ~/NexaForge && unzip ~/storage/downloads/<arquivo>.zip -d ~/NexaForge"
    exit 1
    ;;
esac

# Restaura permissoes executaveis perdidas ao baixar ZIP pelo GitHub
chmod +x "$PROJECT_ROOT/gradlew" "$SCRIPT_DIR"/*.sh "$SCRIPT_DIR"/*.py 2>/dev/null || true

PREFIX_DIR="${PREFIX:-/data/data/com.termux/files/usr}"
SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk}"
CMDLINE_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

echo "============================================================"
echo " NexaForge Studio — Passos 1 e 2: Ambiente Termux ARM64"
echo "============================================================"

find_java_home() {
  for cand in \
    "${JAVA_HOME:-}" \
    "$PREFIX_DIR/lib/jvm/java-21-openjdk" \
    "/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk" \
    "$PREFIX_DIR/lib/jvm/java-17-openjdk" \
    "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk"; do
    if [ -n "$cand" ] && [ -x "$cand/bin/java" ]; then
      echo "$cand"
      return 0
    fi
  done
  return 1
}

NEED_PKG_INSTALL="$REFRESH_PKG"
if [ "$NEED_PKG_INSTALL" = false ]; then
  if ! find_java_home >/dev/null 2>&1 && ! command -v java >/dev/null 2>&1; then
    NEED_PKG_INSTALL=true
  fi
  for cmd in aapt2 clang clang++ cmake ninja make cargo rustc git python3 unzip zip curl wget; do
    if ! command -v "$cmd" >/dev/null 2>&1; then
      NEED_PKG_INSTALL=true
      break
    fi
  done
  if [ ! -f "$PREFIX_DIR/include/android/log.h" ] || [ ! -f "$PREFIX_DIR/include/jni.h" ]; then
    NEED_PKG_INSTALL=true
  fi
fi

if command -v pkg >/dev/null 2>&1; then
  if [ "$NEED_PKG_INSTALL" = true ]; then
    echo "[1/5] Instalando ferramentas e dependencias necessarias no Termux..."
    pkg update -y
    if ! find_java_home >/dev/null 2>&1; then
      if ! pkg install -y openjdk-21; then
        echo "[AVISO] openjdk-21 indisponivel neste espelho; instalando openjdk-17..."
        pkg install -y openjdk-17
      fi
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
    pkg install -y apksigner >/dev/null 2>&1 || true
    pkg install -y android-tools >/dev/null 2>&1 || true
    pkg install -y ndk-multilib >/dev/null 2>&1 || true
  else
    echo "[1/5] Pacotes Termux obrigatorios ja instalados; reutilizando sem reinstalar."
    if ! command -v apksigner >/dev/null 2>&1; then
      pkg install -y apksigner >/dev/null 2>&1 || true
    fi
    if ! command -v adb >/dev/null 2>&1; then
      pkg install -y android-tools >/dev/null 2>&1 || true
    fi
  fi
else
  echo "[AVISO] Gerenciador 'pkg' nao encontrado; pulando instalacao de pacotes Termux."
fi

if JAVA_FOUND="$(find_java_home)"; then
  export JAVA_HOME="$JAVA_FOUND"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

if command -v rustup >/dev/null 2>&1; then
  if ! rustup target list --installed 2>/dev/null | grep -qx "aarch64-linux-android"; then
    echo "[RUST] Adicionando target aarch64-linux-android via rustup..."
    rustup target add aarch64-linux-android
  fi
fi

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

chmod +x "$SDK_DIR/cmdline-tools/latest/bin/"* 2>/dev/null || true
if command -v termux-fix-shebang >/dev/null 2>&1; then
  termux-fix-shebang "$SDK_DIR/cmdline-tools/latest/bin/"* 2>/dev/null || true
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
  echo "[3/5] Android SDK 35 ja instalado em $SDK_DIR (reutilizando)."
fi

export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
printf 'sdk.dir=%s\n' "$SDK_DIR" > "$PROJECT_ROOT/local.properties"

echo "[4/5] Configurando perfil sequencial ARM64 e aapt2 em ~/.gradle/gradle.properties..."
AAPT2_BIN="$(command -v aapt2 2>/dev/null || echo "$PREFIX_DIR/bin/aapt2")"
mkdir -p "$HOME/.gradle"
python3 - "$HOME/.gradle/gradle.properties" "$AAPT2_BIN" << 'PY'
import pathlib, re, sys
gp = pathlib.Path(sys.argv[1])
aapt2 = sys.argv[2]
lines = [
    "# BEGIN NEXAFORGE TERMUX",
    "org.gradle.parallel=false",
    "org.gradle.workers.max=1",
    "org.gradle.caching=true",
    "org.gradle.vfs.watch=false",
]
if aapt2 and pathlib.Path(aapt2).exists():
    lines.append(f"android.aapt2FromMavenOverride={aapt2}")
lines.append("# END NEXAFORGE TERMUX\n")
block = "\n".join(lines)
text = gp.read_text(encoding="utf-8") if gp.exists() else ""
text = re.sub(r"# BEGIN NEXAFORGE TERMUX.*?# END NEXAFORGE TERMUX\n?", "", text, flags=re.S)
if text and not text.endswith("\n"):
    text += "\n"
gp.write_text(text + block, encoding="utf-8")
PY

echo "[5/5] Aplicando permissoes executaveis e executando diagnostico..."
chmod +x "$PROJECT_ROOT/gradlew" "$SCRIPT_DIR"/*.sh "$SCRIPT_DIR"/*.py 2>/dev/null || true

"$SCRIPT_DIR/termux_check_env.sh"

echo ""
echo "Proximo passo automatico (executa etapas 3 a 10):"
echo "  bash scripts/termux_all.sh"
