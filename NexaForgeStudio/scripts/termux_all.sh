#!/usr/bin/env bash
set -euo pipefail

# Orquestrador unico do NexaForge Studio no Termux ARM64 (Passos 1 a 10).
# Ideal para uso logo apos baixar e extrair o ZIP do GitHub no smartphone:
#   bash scripts/termux_all.sh

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

export PYTHONDONTWRITEBYTECODE=1

BUILD_TYPE="debug"
NO_INSTALL=false
OFFLINE_FLAG=""
IN_PROCESS_FLAG=""
CLEAN_FLAG=""
REFRESH_PKG_FLAG=""

for arg in "$@"; do
  case "$arg" in
    --debug) BUILD_TYPE="debug" ;;
    --release) BUILD_TYPE="release" ;;
    --no-install) NO_INSTALL=true ;;
    --offline) OFFLINE_FLAG="--offline" ;;
    --in-process) IN_PROCESS_FLAG="--in-process" ;;
    --clean) CLEAN_FLAG="--clean" ;;
    --refresh-pkg) REFRESH_PKG_FLAG="--refresh-pkg" ;;
    *)
      echo "Uso: $0 [--debug|--release] [--no-install] [--offline] [--in-process] [--clean] [--refresh-pkg]"
      exit 2
      ;;
  esac
done

case "$PROJECT_ROOT" in
  /sdcard/*|/storage/*|/mnt/*)
    echo "[ERRO] O projeto esta em armazenamento compartilhado ($PROJECT_ROOT), onde Android bloqueia permissoes executaveis."
    echo "Extraia o ZIP do GitHub dentro da home do Termux (\$HOME):"
    echo "  mkdir -p ~/NexaForge && unzip ~/storage/downloads/<arquivo>.zip -d ~/NexaForge"
    exit 1
    ;;
esac

chmod +x "$PROJECT_ROOT/gradlew" "$SCRIPT_DIR"/*.sh "$SCRIPT_DIR"/*.py 2>/dev/null || true

echo "============================================================"
echo " NexaForge Studio — Pipeline Completo Termux ARM64 (1 -> 10)"
echo "============================================================"
echo "Regra ativa: compilacao sequencial | 1 worker Gradle | sem paralelismo"
echo "             memoria controlada | cache reutilizado"
echo "============================================================"

echo ""
echo ">>> [Passos 1 e 2/10] Preparando ambiente Termux e instalando ferramentas..."
bash "$SCRIPT_DIR/termux_setup_env.sh" ${REFRESH_PKG_FLAG:+$REFRESH_PKG_FLAG}

echo ""
echo ">>> [Passo 3/10] Baixando/reaproveitando bibliotecas nativas do projeto..."
bash "$SCRIPT_DIR/fetch_native_deps.sh"

echo ""
echo ">>> [Passo 4/10] Compilando C/C++ (MNN) e Rust (tokenizers-cpp) para ARM64 (sequencial)..."
bash "$SCRIPT_DIR/termux_build_native.sh" --skip-fetch ${CLEAN_FLAG:+$CLEAN_FLAG}

echo ""
echo ">>> [Passos 5 a 8/10] Compilando APK ($BUILD_TYPE), integrando JNI/C++/Rust e validando ELF64/assinatura..."
APK_ARGS=("--$BUILD_TYPE" "--skip-native")
[ -n "$OFFLINE_FLAG" ] && APK_ARGS+=("$OFFLINE_FLAG")
[ -n "$IN_PROCESS_FLAG" ] && APK_ARGS+=("$IN_PROCESS_FLAG")
[ -n "$CLEAN_FLAG" ] && APK_ARGS+=("$CLEAN_FLAG")
bash "$SCRIPT_DIR/termux_build_apk.sh" "${APK_ARGS[@]}"

if [ "$NO_INSTALL" = false ]; then
  echo ""
  echo ">>> [Passos 9 e 10/10] Instalando APK no smartphone e validando inicializacao..."
  bash "$SCRIPT_DIR/termux_install_and_test.sh" "--$BUILD_TYPE"
else
  echo ""
  echo ">>> [Passos 9 e 10/10] Pulados conforme solicitado (--no-install)."
fi

echo ""
echo "============================================================"
echo " Processo Termux concluido!"
echo "============================================================"
