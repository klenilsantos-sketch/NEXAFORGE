# Guia Técnico de Compilação Nativa no Termux (Samsung SM-A175F / Android 16 ARM64)

Este documento descreve a arquitetura de compilação direta no smartphone Android (`aarch64` / `arm64-v8a`) usando apenas ferramentas gratuitas e open-source no **Termux 0.118.3+**, mantendo o fluxo de CI (`.github/workflows/main.yml`) 100% preservado.

## 1. Perfis Isolados de Build

- **CI / Desktop (`gradle.properties`):** mantém compilação paralela (`org.gradle.parallel=true`, `org.gradle.workers.max=4`, `-Xmx3072m`) para runners GitHub Actions / computadores.
- **Termux ARM64 ~4 GB RAM (`scripts/termux_build_apk.sh`):** injeta via linha de comando o modo sequencial de baixa memória (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false -Dorg.gradle.workers.max=1 -Xmx1536m`), com opção `--in-process` (`-Dkotlin.compiler.execution.strategy=in-process`) caso haja pressão extrema de RAM.
- **Native Prebuilt Bridge (`app/build.gradle.kts`):** quando `-PnexaforgeUsePrebuiltNative=true` é passado pelo script Termux, o AGP usa o `aapt2` ARM64 nativo (`-Pandroid.aapt2FromMavenOverride`) e empacota `libnexaforge_native.so`, `libstable_diffusion_core.so` (e `libc++_shared.so` se exigida em `DT_NEEDED`) junto com `libMNN.so`, validando cada ELF64 ARM64 na tarefa `verifyPrebuiltArm64Libs`.

## 2. Versões e Commits Fixados (`third_party`)

| Dependência | Origem | Tag / Commit Fixado | Motivo Técnico |
| --- | --- | --- | --- |
| `cpp-httplib` | `yhirose/cpp-httplib` | `v0.18.7` (`5814e121dfb5049f72a5c3956c3c8961b40da78b`) | Servidor HTTP loopback compatível com `stable_diffusion_core.cpp` |
| `json` | `nlohmann/json` | `v3.11.3` (`9cca280a4d0ccf0c08f47a99aa71d1b0e52f8d03`) | Parser JSON C++17 estável |
| `stb` | `nothings/stb` | `904aa67e1e2d1dec92959df63e700b166d5c1022` | Último commit com `stb_image_resize2.h` na raiz (evita quebra pós-movimentação para `deprecated/`) |
| `xtl` | `xtensor-stack/xtl` | `0.7.7` (`8ca971fa5fbb57cfe3ff577fae61ce3da84b0e26`) | Requisito exato de `xtensor 0.25.0` |
| `xsimd` | `xtensor-stack/xsimd` | `12.1.1` (`cfd93f495994149bf5c8b5be766786783d303c30`) | NEON64 compatível com `xtensor 0.25.0` |
| `xtensor` | `xtensor-stack/xtensor` | `0.25.0` (`81bc777940be9bfb053d28a5e33dd6e80f266b08`) | C++17 + patch automático para Clang em `xexpression_traits.hpp` (`__clang__`) |
| `xtensor-blas` | `xtensor-stack/xtensor-blas` | `0.21.0` (`9fc0cc445ee2482d1d0b9254c0b02f0d0c264c14`) | Álgebra linear compatível com `xtensor 0.25.0` |
| `mnn` | `alibaba/MNN` | `3.6.1` (`ea44a3ebd5dd6348eea501047b17c43aa3ecccb6`) | Alinhamento exato à `libMNN.so` pré-empacotada (`3.6.1`) |
| `tokenizers-cpp` | `xororz/tokenizers-cpp` | `1dbea2476a5bd36a1c4bd53485cca7d05668ff06` | Submodules `msgpack` + `sentencepiece` + bridge Rust ARM64 |

### Blindagens Nativas Implementadas
- **CMake 4.x:** `CMAKE_POLICY_VERSION_MINIMUM=3.10` no `CMakeLists.txt` e em `termux_build_native.sh` para compatibilidade com `MNN 3.6.1`, `msgpack` e `sentencepiece`.
- **Sysroot Isolado (`sysroot-lib`):** `termux_build_native.sh` copia apenas bibliotecas Bionic/NDK reais e valida `DT_SONAME` para impedir linkagem acidental com bibliotecas de host do Termux (ex.: `libz.so.1`).
- **Alinhamento 16 KB (`0x4000`):** obrigatório em `PT_LOAD` para compatibilidade com Android 15/16 (kernel Linux 6.12 do SM-A175F).
- **`libc++_shared.so`:** se detectada em `DT_NEEDED`, é copiada para o APK e pré-carregada com `runCatching { System.loadLibrary("c++_shared") }` no Kotlin (`NexaForgeApp`, `ImageBackendService`, `MnnModelStore`).

## 3. Sequência Mínima de Comandos no SM-A175F (após baixar o ZIP do GitHub)

> **Regra importante do Termux:** Nunca descompacte nem compile dentro de `/sdcard/Download` ou `~/storage/downloads` (armazenamento compartilhado Android bloqueia `chmod +x` e symlinks). Extraia sempre dentro de `$HOME` (ex.: `~/NexaForge`).

```bash
# 0. Extrair o ZIP baixado do GitHub na home do Termux
mkdir -p ~/NexaForge
unzip ~/storage/downloads/<nome-do-zip-do-github>.zip -d ~/NexaForge
cd ~/NexaForge/*/NexaForgeStudio

# 1. Instalar dependências gratuitas do Termux, Android SDK 35 e corrigir permissões/aapt2
bash scripts/termux_setup_env.sh

# 2. Baixar dependências C++/Rust fixadas (e crates Rust para offline opcional)
./scripts/fetch_native_deps.sh

# 3. Compilar libnexaforge_native.so e libstable_diffusion_core.so + validar ELF64 ARM64
./scripts/termux_build_native.sh --skip-fetch

# 4. Compilar e validar APK Debug instalável (use --in-process se RAM ficar justa)
./scripts/termux_build_apk.sh --debug
```

## 4. Modelos Gratuitos e Open-Source Compatíveis (Sem API/Chave)

Já configurados em `MnnModelDownloader.kt` (com espelho automático `hf-mirror.com` e retomada HTTP Range):

1. **Geração SD 1.5 CPU MNN (`xororz/sd-mnn`, CreativeML Open RAIL-M, ~1.1 GB cada):**
   - `Anything V5.0` (`anythingv5cpu`)
   - `Absolute Reality v1.8.1` (`absoluterealitycpu`)
   - `ChilloutMix` (`chilloutmixcpu`)
   - `QteaMix` (`qteamixcpu`)
   - `CuteYukiMix` (`cuteyukimixcpu`)
2. **Segmentação / Matting Local IA 1 & IA 2 (Apache-2.0, opcionais além do ML Kit embutido):**
   - `MediaPipe Selfie Multiclass 256x256` (`.tflite`, ~16 MB)
   - `MediaPipe Hair Segmenter` (`.tflite`, ~14 MB)
   - `U2-Net Human Matting` (`.onnx`, ~176 MB)
