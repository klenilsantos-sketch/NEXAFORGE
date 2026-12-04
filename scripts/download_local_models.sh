#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Script de instalação dos modelos neurais ONNX CPU locais (100% gratuitos)
# Para que serve: baixar após o `git clone` os pesos ONNX locais usados pelo
# servidor Web/Node (LCM-Tiny-SD, LaMa Inpainting e U2-Net Human Segmentation),
# pois os arquivos excedem o limite de 100 MB por arquivo do GitHub.
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODELS_DIR="$ROOT_DIR/local_models"

mkdir -p \
  "$MODELS_DIR/lama_inpaint" \
  "$MODELS_DIR/u2net_human_seg" \
  "$MODELS_DIR/lcm_tiny_sd/tokenizer" \
  "$MODELS_DIR/lcm_tiny_sd/scheduler" \
  "$MODELS_DIR/lcm_tiny_sd/text_encoder" \
  "$MODELS_DIR/lcm_tiny_sd/vae_encoder" \
  "$MODELS_DIR/lcm_tiny_sd/unet" \
  "$MODELS_DIR/lcm_tiny_sd/vae_decoder"

download_if_missing() {
  local dest="$1"
  local url="$2"
  local min_size="${3:-32}"
  if [ -f "$dest" ] && [ "$(wc -c < "$dest")" -gt "$min_size" ]; then
    echo "[OK] Já existe: ${dest#$ROOT_DIR/}"
    return 0
  fi
  echo "[DOWNLOAD] ${dest#$ROOT_DIR/} <- $url"
  curl -fL --retry 3 --retry-delay 2 -o "${dest}.tmp" "$url"
  mv "${dest}.tmp" "$dest"
}

echo "=== 1/3: Baixando U2-Net Human Segmentation (IA 1 / IA 2) ==="
download_if_missing \
  "$MODELS_DIR/u2net_human_seg/u2net_human_seg.onnx" \
  "https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2net_human_seg.onnx" \
  1024

echo "=== 2/3: Baixando LaMa Fast Fourier Neural Inpainting ==="
download_if_missing \
  "$MODELS_DIR/lama_inpaint/lama_fp32.onnx" \
  "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx" \
  1024

echo "=== 3/3: Baixando LCM-Tiny-SD ONNX CPU (CLIP + VAE + UNet) ==="
LCM_BASE="https://huggingface.co/akameswa/lcm-tiny-sd-onnx-fp16/resolve/main"
for rel in \
  "tokenizer/vocab.json" \
  "tokenizer/merges.txt" \
  "scheduler/scheduler_config.json" \
  "text_encoder/model.onnx" \
  "vae_encoder/model.onnx" \
  "unet/model.onnx" \
  "unet/model.onnx_data" \
  "vae_decoder/model.onnx" \
  "vae_decoder/model.onnx_data"
do
  min_bytes=1024
  case "$rel" in
    *.json|*.txt) min_bytes=32 ;;
  esac
  download_if_missing "$MODELS_DIR/lcm_tiny_sd/$rel" "$LCM_BASE/$rel" "$min_bytes"
done

echo ""
echo "Todos os modelos locais foram instalados em local_models/."
