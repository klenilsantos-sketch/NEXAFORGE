#!/usr/bin/env bash
set -euo pipefail

# Script auxiliar para baixar as dependências C++ originais do Local Dream / MagicWX
# necessárias para compilar libstable_diffusion_core.so com Android NDK + Rust.
# Executar na raiz de NexaForgeStudio/: ./scripts/fetch_native_deps.sh

export GIT_TERMINAL_PROMPT=0
TP_DIR="app/src/main/cpp/third_party"
mkdir -p "$TP_DIR"

clone_if_missing() {
  local name="$1"
  local url="$2"
  local dest="$TP_DIR/$name"
  if [ -d "$dest/.git" ] || [ -f "$dest/CMakeLists.txt" ] || [ -d "$dest/include" ]; then
    echo "[OK] $name já presente em $dest"
    if [ -d "$dest/.git" ] && [ -f "$dest/.gitmodules" ]; then
      git -C "$dest" submodule update --init --recursive --depth 1
    fi
  else
    echo "[CLONE] $name <- $url"
    git clone --depth 1 --recursive "$url" "$dest"
  fi
}

clone_if_missing "cpp-httplib"    "https://github.com/yhirose/cpp-httplib.git"
clone_if_missing "json"           "https://github.com/nlohmann/json.git"
clone_if_missing "stb"            "https://github.com/nothings/stb.git"
clone_if_missing "xtl"            "https://github.com/xtensor-stack/xtl.git"
clone_if_missing "xsimd"          "https://github.com/xtensor-stack/xsimd.git"
clone_if_missing "xtensor"        "https://github.com/xtensor-stack/xtensor.git"
clone_if_missing "xtensor-blas"   "https://github.com/xtensor-stack/xtensor-blas.git"
clone_if_missing "mnn"            "https://github.com/alibaba/MNN.git"
clone_if_missing "tokenizers-cpp" "https://github.com/xororz/tokenizers-cpp.git"

echo ""
echo "Dependências C++ prontas em $TP_DIR."
echo "Certifique-se de ter Rust instalado com o target Android arm64:"
echo "  rustup target add aarch64-linux-android"
echo "Em seguida compile o APK no Android Studio ou via: ./gradlew assembleDebug"
