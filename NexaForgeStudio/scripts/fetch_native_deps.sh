#!/usr/bin/env bash
set -euo pipefail

# Baixa as dependências C++/Rust nativas com versões e commits fixados (reprodutíveis)
# para compilar libstable_diffusion_core.so com Android NDK ou Termux ARM64 + Rust.
# Uso: ./scripts/fetch_native_deps.sh [--force-repin]

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

FORCE_REPIN=false
for arg in "$@"; do
  case "$arg" in
    --force-repin) FORCE_REPIN=true ;;
    *)
      echo "Uso: $0 [--force-repin]"
      exit 2
      ;;
  esac
done

export GIT_TERMINAL_PROMPT=0
TP_DIR="app/src/main/cpp/third_party"
mkdir -p "$TP_DIR"

# Tabela de versões e commits verificados:
#   cpp-httplib    v0.18.7 (5814e121dfb5049f72a5c3956c3c8961b40da78b)
#   json           v3.11.3 (9cca280a4d0ccf0c08f47a99aa71d1b0e52f8d03)
#   stb            904aa67e1e2d1dec92959df63e700b166d5c1022 (pré-movimentação de stb_image_resize2.h para deprecated/)
#   xtl            0.7.7   (8ca971fa5fbb57cfe3ff577fae61ce3da84b0e26)
#   xsimd          12.1.1  (cfd93f495994149bf5c8b5be766786783d303c30)
#   xtensor        0.25.0  (81bc777940be9bfb053d28a5e33dd6e80f266b08)
#   xtensor-blas   0.21.0  (9fc0cc445ee2482d1d0b9254c0b02f0d0c264c14)
#   mnn            3.6.1   (ea44a3ebd5dd6348eea501047b17c43aa3ecccb6) - alinhado a app/src/main/jniLibs/arm64-v8a/libMNN.so
#   tokenizers-cpp 1dbea2476a5bd36a1c4bd53485cca7d05668ff06 (com submodules msgpack e sentencepiece)

clone_pinned() {
  local name="$1"
  local url="$2"
  local kind="$3"   # "tag" ou "commit"
  local ref="$4"
  local commit="$5"
  local recursive="${6:-false}"
  local dest="$TP_DIR/$name"

  if [ -d "$dest/.git" ]; then
    local current_head
    current_head="$(git -C "$dest" rev-parse HEAD 2>/dev/null || echo "")"
    if [ "$current_head" = "$commit" ]; then
      echo "[OK] $name já está no commit fixado (${commit:0:12})"
      if [ "$recursive" = "true" ] && [ -f "$dest/.gitmodules" ]; then
        git -C "$dest" submodule update --init --recursive --depth 1
      fi
      return 0
    fi

    if [ "$FORCE_REPIN" = true ] || [ -z "$current_head" ] || { [ "$name" = "stb" ] && [ ! -f "$dest/stb_image_resize2.h" ]; }; then
      echo "[ATUALIZAR] $name (${current_head:0:12} -> $ref / ${commit:0:12})"
      git -C "$dest" fetch --depth 1 origin "$ref" || git -C "$dest" fetch origin "$ref"
      git -C "$dest" checkout --force --detach "$commit"
      if [ "$recursive" = "true" ] && [ -f "$dest/.gitmodules" ]; then
        git -C "$dest" submodule update --init --recursive --depth 1
      fi
      return 0
    fi

    echo "[AVISO] $name está no commit ${current_head:0:12} (esperado ${commit:0:12}); use --force-repin para alinhar."
    if [ "$recursive" = "true" ] && [ -f "$dest/.gitmodules" ]; then
      git -C "$dest" submodule update --init --recursive --depth 1
    fi
    return 0
  fi

  if [ -f "$dest/CMakeLists.txt" ] || [ -d "$dest/include" ]; then
    echo "[OK] $name já presente (sem metadados .git) em $dest"
    return 0
  fi

  echo "[CLONE] $name @ $ref (${commit:0:12}) <- $url"
  local rec_args=()
  if [ "$recursive" = "true" ]; then
    rec_args=(--recursive)
  fi

  if [ "$kind" = "tag" ]; then
    git clone --depth 1 --branch "$ref" "${rec_args[@]}" "$url" "$dest"
  else
    git init "$dest"
    git -C "$dest" remote add origin "$url"
    if ! git -C "$dest" fetch --depth 1 origin "$commit" 2>/dev/null; then
      git -C "$dest" fetch --filter=blob:none origin
    fi
    git -C "$dest" checkout --detach "$commit"
    if [ "$recursive" = "true" ] && [ -f "$dest/.gitmodules" ]; then
      git -C "$dest" submodule update --init --recursive --depth 1
    fi
  fi

  local checked_head
  checked_head="$(git -C "$dest" rev-parse HEAD)"
  if [ "$checked_head" != "$commit" ]; then
    echo "[ERRO] $name baixado em $checked_head, diferente do commit fixado $commit."
    exit 1
  fi
}

clone_pinned "cpp-httplib"    "https://github.com/yhirose/cpp-httplib.git"      "tag"    "v0.18.7"                                   "5814e121dfb5049f72a5c3956c3c8961b40da78b" "false"
clone_pinned "json"           "https://github.com/nlohmann/json.git"            "tag"    "v3.11.3"                                   "9cca280a4d0ccf0c08f47a99aa71d1b0e52f8d03" "false"
clone_pinned "stb"            "https://github.com/nothings/stb.git"             "commit" "904aa67e1e2d1dec92959df63e700b166d5c1022"  "904aa67e1e2d1dec92959df63e700b166d5c1022" "false"
clone_pinned "xtl"            "https://github.com/xtensor-stack/xtl.git"        "tag"    "0.7.7"                                     "8ca971fa5fbb57cfe3ff577fae61ce3da84b0e26" "false"
clone_pinned "xsimd"          "https://github.com/xtensor-stack/xsimd.git"      "tag"    "12.1.1"                                    "cfd93f495994149bf5c8b5be766786783d303c30" "false"
clone_pinned "xtensor"        "https://github.com/xtensor-stack/xtensor.git"    "tag"    "0.25.0"                                    "81bc777940be9bfb053d28a5e33dd6e80f266b08" "false"
clone_pinned "xtensor-blas"   "https://github.com/xtensor-stack/xtensor-blas.git" "tag"  "0.21.0"                                    "9fc0cc445ee2482d1d0b9254c0b02f0d0c264c14" "false"
clone_pinned "mnn"            "https://github.com/alibaba/MNN.git"              "tag"    "3.6.1"                                     "ea44a3ebd5dd6348eea501047b17c43aa3ecccb6" "false"
clone_pinned "tokenizers-cpp" "https://github.com/xororz/tokenizers-cpp.git"    "commit" "1dbea2476a5bd36a1c4bd53485cca7d05668ff06"  "1dbea2476a5bd36a1c4bd53485cca7d05668ff06" "true"

# Correção idempotente para Clang no xtensor 0.25.0:
# Clang define __GNUC__ == 4, então `#if defined(__GNUC__) && (__GNUC__ > 6)` precisa incluir `|| defined(__clang__)`.
XTENSOR_TRAITS="$TP_DIR/xtensor/include/xtensor/xexpression_traits.hpp"
if [ -f "$XTENSOR_TRAITS" ]; then
  python3 - "$XTENSOR_TRAITS" << 'PY'
import pathlib, sys
path = pathlib.Path(sys.argv[1])
src = path.read_text(encoding="utf-8")
old = "#if defined(__GNUC__) && (__GNUC__ > 6)"
new = "#if (defined(__GNUC__) && (__GNUC__ > 6)) || defined(__clang__)"
if "defined(__clang__)" not in src and old in src:
    path.write_text(src.replace(old, new, 1), encoding="utf-8")
    print("[PATCH] xtensor/xexpression_traits.hpp corrigido para Clang.")
else:
    print("[OK] xtensor/xexpression_traits.hpp já compatível com Clang.")
PY
fi

# Garante visibilidade de stb_image_resize2.h na raiz ou em deprecated/
if [ ! -f "$TP_DIR/stb/stb_image_resize2.h" ] && [ -f "$TP_DIR/stb/deprecated/stb_image_resize2.h" ]; then
  cp -f "$TP_DIR/stb/deprecated/stb_image_resize2.h" "$TP_DIR/stb/stb_image_resize2.h"
  echo "[PATCH] Copiado stb_image_resize2.h de deprecated/ para raiz de stb/."
fi

# Remove wrappers gradle de terceiros (ex.: MNN) que não devem interferir no build principal.
find "$TP_DIR" -name gradle-wrapper.jar -delete 2>/dev/null || true

# Pre-baixa crates Rust quando cargo estiver disponivel (reutiliza cache offline ja existente).
if command -v cargo >/dev/null 2>&1 && [ -f "$TP_DIR/tokenizers-cpp/rust/Cargo.toml" ]; then
  if [ "$FORCE_REPIN" = false ] && cargo fetch --offline --manifest-path "$TP_DIR/tokenizers-cpp/rust/Cargo.toml" >/dev/null 2>&1; then
    echo "[OK] Crates Rust de tokenizers-cpp ja estao em cache offline; reutilizando."
  else
    echo "[RUST] Pre-carregando dependencias Cargo de tokenizers-cpp..."
    cargo fetch --manifest-path "$TP_DIR/tokenizers-cpp/rust/Cargo.toml" || true
  fi
fi

echo ""
echo "Dependências C++ prontas em $TP_DIR (versões fixadas e patch Clang aplicado)."
if [ -n "${PREFIX:-}" ] && echo "${PREFIX}" | grep -q "com.termux"; then
  echo "Ambiente Termux detectado: execute ./scripts/termux_build_native.sh e depois ./scripts/termux_build_apk.sh"
else
  echo "Certifique-se de ter Rust instalado com o target Android arm64:"
  echo "  rustup target add aarch64-linux-android"
  echo "Em seguida compile o APK no Android Studio ou via: ./gradlew assembleDebug"
fi
