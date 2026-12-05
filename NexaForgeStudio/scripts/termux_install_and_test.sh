#!/usr/bin/env bash
set -euo pipefail

# Passos 9 e 10: Instala o APK gerado no proprio smartphone e testa a inicializacao.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

BUILD_TYPE="debug"
APK_ARG=""
SKIP_LAUNCH=false

for arg in "$@"; do
  case "$arg" in
    --debug) BUILD_TYPE="debug" ;;
    --release) BUILD_TYPE="release" ;;
    --skip-launch) SKIP_LAUNCH=true ;;
    *.apk) APK_ARG="$arg" ;;
    *)
      echo "Uso: $0 [--debug|--release] [--skip-launch] [caminho/para/app.apk]"
      exit 2
      ;;
  esac
done

APK_PATH="$APK_ARG"
if [ -z "$APK_PATH" ]; then
  APK_PATH="$(find "$PROJECT_ROOT/app/build/outputs/apk/$BUILD_TYPE" -name "*.apk" -type f | head -n 1 || true)"
fi

if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
  echo "[ERRO] APK nao encontrado para build '$BUILD_TYPE'."
  echo "Compile primeiro com: bash scripts/termux_build_apk.sh --$BUILD_TYPE"
  exit 1
fi

PKG_ID="com.nexaforge.studio.debug"
if [ "$BUILD_TYPE" = "release" ]; then
  PKG_ID="com.nexaforge.studio"
fi
MAIN_ACTIVITY="com.nexaforge.studio.MainActivity"

echo "============================================================"
echo " NexaForge Studio — Passos 9 e 10: Instalacao e Teste"
echo "============================================================"
echo "APK:       $APK_PATH"
echo "Pacote:    $PKG_ID"
echo "============================================================"

# Passo 9: Instalacao automatica via ADB local (Wireless Debugging) ou Instalador do Android
if command -v adb >/dev/null 2>&1 && [ "$(adb get-state 2>/dev/null || echo "")" = "device" ]; then
  echo "[Passo 9/10] Instalando APK via ADB local..."
  adb install -r -d "$APK_PATH"
  echo "[OK] APK instalado via ADB."

  if [ "$SKIP_LAUNCH" = false ]; then
    echo "[Passo 10/10] Testando inicializacao do aplicativo ($PKG_ID)..."
    adb shell am force-stop "$PKG_ID" >/dev/null 2>&1 || true
    adb logcat -c >/dev/null 2>&1 || true
    adb shell am start -W -n "$PKG_ID/$MAIN_ACTIVITY"
    sleep 2
    APP_PID="$(adb shell pidof -s "$PKG_ID" 2>/dev/null | tr -d '\r\n' || true)"
    if [ -n "$APP_PID" ]; then
      echo "[OK] Aplicativo em execucao (PID: $APP_PID)."
    else
      echo "[AVISO] Processo ainda inicializando ou nao visivel via pidof."
    fi

    FATAL_LINES="$(adb logcat -d -t 150 | grep -E "FATAL EXCEPTION|UnsatisfiedLinkError|AndroidRuntime" || true)"
    if [ -n "$FATAL_LINES" ]; then
      echo "[ALERTA] Foram detectadas mensagens criticas no logcat:"
      echo "$FATAL_LINES"
      exit 1
    fi
    echo "[OK] Inicializacao verificada sem erros fatais ou UnsatisfiedLinkError."
  fi
  exit 0
fi

# Fallback sem ADB conectado: copia para Downloads (se acessivel) e abre o instalador nativo do Android
INSTALL_TARGET="$APK_PATH"
if [ -d "$HOME/storage/downloads" ] && [ -w "$HOME/storage/downloads" ]; then
  DEST_APK="$HOME/storage/downloads/NexaForgeStudio-${BUILD_TYPE}.apk"
  cp -f "$APK_PATH" "$DEST_APK"
  INSTALL_TARGET="$DEST_APK"
  echo "[OK] APK copiado para Downloads: $DEST_APK"
fi

echo "[Passo 9/10] Abrindo instalador do Android para concluir a instalacao no aparelho..."
if command -v termux-open >/dev/null 2>&1; then
  termux-open "$INSTALL_TARGET" || true
elif command -v am >/dev/null 2>&1; then
  am start -a android.intent.action.VIEW -t "application/vnd.android.package-archive" -d "file://$INSTALL_TARGET" >/dev/null 2>&1 || true
fi

echo ""
echo "Se a janela de instalacao nao abriu automaticamente:"
echo "  1) Rode uma vez: termux-setup-storage && cp \"$APK_PATH\" ~/storage/downloads/NexaForgeStudio-${BUILD_TYPE}.apk"
echo "  2) Abra o arquivo em Downloads no gerenciador de arquivos e toque em 'Instalar'."
echo "  (Opcional sem sair do Termux: conecte Depuracao Sem Fio com 'adb connect localhost:<porta>' e rode novamente este script.)"
echo ""
echo "[Passo 10/10] Checklist de teste apos abrir o app instalado:"
echo "  - Confirmar abertura da tela inicial (Vitrine de Veiculos)."
echo "  - Abrir Configuracoes -> Backup -> 'Backup concluido' -> tocar no texto sublinhado 'Excluir aplicativo' para abrir o Editor."
echo "  - Abrir Geracao e conferir os modelos e bibliotecas nativas carregadas sem erro."
