# Inventário Técnico e de Licenças — Etapa 0

Inspeção realizada diretamente nos repositórios clonados em `/app/applet/imported/` em 03/12/2026.

## 1. Backups dos Repositórios Originais
Armazenados intactos em `/app/applet/backups_originais/`:

| Repositório de origem | Arquivo de backup | Tamanho | SHA-256 |
| --- | --- | --- | --- |
| `https://github.com/klenilsantos-sketch/STUDIO.git` | `backups_originais/STUDIO_original.tar.gz` | 6.0 MB | `d0853299bda16ec4567dd8e7be214ecc9b7330eba0fb361943453cf0358bae21` |
| `https://github.com/xororz/local-dream.git` | `backups_originais/local-dream_original.tar.gz` | 13 MB | `8fc795efdc61ae3898806586b2143122a3958880faae014c848ddc758e0f58ee` |
| `https://github.com/Pangu-Immortal/MagicWX.git` | `backups_originais/MagicWX_original.tar.gz` | 9.0 MB | `182aeb3b2800f2a547049f6976dd2805ee3b75f7e7c1062b20fb5fa1fdcbcf5f` |

---

## 2. Inventário Verificado dos Três Projetos

### A. `STUDIO` (`imported/STUDIO/`)
- **Tecnologias encontradas:**
  - Base Python/Kivy (`app/main.py`, `app/ui_principal.py`, `app/customization_center.py`, `app/backup_manager.py`, `buildozer.spec`, `requirements.txt`).
  - Motores Python (`engine/segmentation.py`, `engine/vision_mediapipe.py`, `engine/body_selection.py`, `engine/matting_refine.py`, `engine/skeleton_fusion.py`, `engine/local_ai_bridge.py`, `engine/age_engine.py`, etc.).
  - Interface React/Vite em paralelo (`src/App.tsx`, `server.ts`, `package.json`).
- **Licença observada:** **Nenhum arquivo `LICENSE` encontrado** na raiz de `imported/STUDIO/`. `metadata.json` identifica `"STUDIO ANDROID CPU"`. É necessária definição/confirmação de licença pelo autor antes de redistribuição.
- **Modelos/Pesos observados:** `models/age_profiles.json`, `models/anatomical_definitions.py`, `models/local_ai/README.md` (não há pacote completo de pesos TFLite/ONNX embutidos).
- **Restrição técnica:** `requirements.txt` lista `mediapipe==0.10.14` (desktop wheel) e observa explicitamente que o wheel desktop não compila direto via python-for-android, exigindo runtime Android compatível (TFLite/MediaPipe Android AAR).

### B. `local-dream` (`imported/local-dream/`)
- **Tecnologias encontradas:**
  - App Android Kotlin/Jetpack Compose (`applicationId = "io.github.xororz.localdream"`, `compileSdk = 37`, `minSdk = 28`, `targetSdk = 37`, ABI `arm64-v8a`).
  - Backend C++/MNN em `app/src/main/cpp/` (inclui `3rdparty/MNN`, `3rdparty/stable-diffusion.cpp`, `3rdparty/cpp-httplib`, `3rdparty/json`, `src/PipelineSd15Cpu.hpp`, `src/PromptProcessor.hpp`, `src/RequestParser.hpp`, `src/main.cpp`).
- **Licença observada:** Arquivo `LICENSE` na raiz = **Attribution-NonCommercial 4.0 International (CC BY-NC 4.0)**.
  - **Restrição:** Uso não comercial; exige atribuição, indicação de modificações e proibição de uso comercial sem permissão do titular.
- **Modelos/Pesos observados:** `assets/` contém apenas `demo1.jpg` e `icon.png`. Não inclui pesos completos do Stable Diffusion 1.5.

### C. `MagicWX` (`imported/MagicWX/`)
- **Tecnologias encontradas:**
  - App Android Kotlin/Compose (`applicationId = "com.qihao.open.rwkv"`, `compileSdk = 37`, `minSdk = 24`, `targetSdk = 37`, ABI `arm64-v8a`).
  - Camada de imagem (`model/image/ImageGenerationEngine.kt`, `LocalDreamImageProtocol.kt`, `MnnImageGenerationAdapter.kt`, `service/ImageGenerationService.kt`, `service/ImageBackendService.kt`, `app/src/main/cpp/magicwx_image_backend.cpp` e `app/src/main/cpp/localdream/*.hpp`).
  - Bibliotecas nativas pré-compiladas presentes em `app/src/main/jniLibs/arm64-v8a/`: `libMNN.so` e `libstable_diffusion_core.so`.
- **Licença observada:** Arquivo `LICENSE` na raiz = **PolyForm Noncommercial License 1.0.0**.
  - **Conflito documental detectado:** A linha 166 do `README.md` em inglês menciona MIT License, porém o texto em chinês (linha 192) e o arquivo `LICENSE` efetivo impõem **PolyForm Noncommercial 1.0.0** (uso estritamente não comercial).
- **Modelos/Pesos observados:** Não inclui pesos completos do Stable Diffusion 1.5.

---

## 3. Conclusão de Conformidade de Licenças
1. **Não assumir uso comercial** para nenhum trecho oriundo de `local-dream` (`CC BY-NC 4.0`) ou `MagicWX` (`PolyForm Noncommercial 1.0.0`).
2. **Preservar avisos e cabeçalhos originais** em qualquer adaptação futura.
3. **Revisão jurídica obrigatória** antes de publicar, distribuir ou comercializar o `NexaForgeStudio`.
