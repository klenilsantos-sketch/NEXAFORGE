#!/usr/bin/env bash
set -euo pipefail

# Atalho raiz em NexaForgeStudio/ para compilar, validar e instalar o APK no Termux com 1 comando:
#   bash termux_build.sh

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec bash "$SCRIPT_DIR/scripts/termux_all.sh" "$@"
