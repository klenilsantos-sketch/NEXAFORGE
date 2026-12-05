#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Script de instalação dos modelos neurais ONNX CPU locais (100% gratuitos)
# Uso padrão: instala os motores base (~1.4 GB):
#   u2net_human_seg, lama_inpaint, lcm_tiny_sd
#
# Opcional para pesos dedicados offline das 4 novas IAs (sem safety_checker):
#   bash scripts/download_local_models.sh --engine epicrealism_cpu
#   bash scripts/download_local_models.sh --engine realistic_vision_cpu
#   bash scripts/download_local_models.sh --engine modi_3d_cpu
#   bash scripts/download_local_models.sh --engine redshift_3d_cpu
#   bash scripts/download_local_models.sh --all
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODELS_DIR="$ROOT_DIR/local_models"

DOWNLOAD_ALL=false
TARGET_ENGINE=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --all)
      DOWNLOAD_ALL=true
      shift
      ;;
    --engine)
      TARGET_ENGINE="${2:-}"
      shift 2
      ;;
    *)
      echo "Uso: $0 [--all | --engine <epicrealism_cpu|realistic_vision_cpu|modi_3d_cpu|redshift_3d_cpu>]"
      exit 1
      ;;
  esac
done

download_if_missing() {
  local dest="$1"
  local url="$2"
  local min_size="${3:-32}"
  mkdir -p "$(dirname "$dest")"
  if [ -f "$dest" ] && [ "$(wc -c < "$dest")" -gt "$min_size" ]; then
    echo "[OK] Já existe: ${dest#$ROOT_DIR/}"
    return 0
  fi
  echo "[DOWNLOAD] ${dest#$ROOT_DIR/} <- $url"
  curl -fL --retry 3 --retry-delay 2 -o "${dest}.tmp" "$url"
  mv "${dest}.tmp" "$dest"
}

download_sd_onnx_repo() {
  local folder_name="$1"
  local hf_base="$2"
  local include_vae_data="$3"

  echo "=== Instalando $folder_name ($hf_base) ==="
  local files=(
    "tokenizer/vocab.json"
    "tokenizer/merges.txt"
    "scheduler/scheduler_config.json"
    "text_encoder/model.onnx"
    "vae_encoder/model.onnx"
    "unet/model.onnx"
    "unet/model.onnx_data"
    "vae_decoder/model.onnx"
  )
  if [ "$include_vae_data" = "true" ]; then
    files+=("vae_decoder/model.onnx_data")
  fi

  for rel in "${files[@]}"; do
    local min_bytes=1024
    case "$rel" in
      *.json|*.txt) min_bytes=32 ;;
    esac
    download_if_missing "$MODELS_DIR/$folder_name/$rel" "$hf_base/$rel" "$min_bytes"
  done
}

install_base_models() {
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
  download_sd_onnx_repo "lcm_tiny_sd" "https://huggingface.co/akameswa/lcm-tiny-sd-onnx-fp16/resolve/main" "true"
}

install_extra_engine() {
  case "$1" in
    epicrealism_cpu)
      download_sd_onnx_repo "epicrealism_cpu" "https://huggingface.co/TheyCallMeHex/epiCRealism-ONNX/resolve/main" "false"
      ;;
    realistic_vision_cpu)
      download_sd_onnx_repo "realistic_vision_cpu" "https://huggingface.co/Heliosoph/realistic-vision-hyper-onnx/resolve/main" "false"
      ;;
    modi_3d_cpu)
      download_sd_onnx_repo "modi_3d_cpu" "https://huggingface.co/TheyCallMeHex/Mo-Di-Diffusion-ONNX/resolve/main" "false"
      ;;
    redshift_3d_cpu)
      download_sd_onnx_repo "redshift_3d_cpu" "https://huggingface.co/TheyCallMeHex/Redshift-Diffusion-ONNX/resolve/main" "false"
      ;;
    *)
      echo "Motor desconhecido: $1"
      exit 1
      ;;
  esac
}

if [ -n "$TARGET_ENGINE" ]; then
  install_extra_engine "$TARGET_ENGINE"
elif [ "$DOWNLOAD_ALL" = "true" ]; then
  install_base_models
  install_extra_engine "epicrealism_cpu"
  install_extra_engine "realistic_vision_cpu"
  install_extra_engine "modi_3d_cpu"
  install_extra_engine "redshift_3d_cpu"
else
  install_base_models
fi

echo ""
echo "Instalação concluída em local_models/."
