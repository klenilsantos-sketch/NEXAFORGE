# Riscos e Bloqueios Técnicos — Etapa 0

Data: 03/12/2026

## 1. Bloqueio Crítico de Ambiente para Compilação Android (Etapa 1 em diante)
Durante a inspeção do ambiente atual de execução (`/app/applet`), foi constatado:
- **Ferramentas ausentes no container:** `java` / `javac` (JDK), `gradle`, `ANDROID_HOME` (Android SDK), Android NDK, `cmake` e `adb` **não estão instalados** neste ambiente.
- **Ferramentas presentes:** `python3`, `node`, `npm`, `g++`, `git`, `tar`, `sha256sum`.
- **Dispositivo físico:** Nenhum aparelho Samsung Galaxy A17 4G (`SM-A175F`) conectado para instalação/validação de APK.

**Impacto direto (Regra 7 do Manual 1):**
- A **Etapa 0 (Preparação)** pode ser concluída integralmente neste ambiente.
- A partir da **Etapa 1 (Projeto Android vazio)**, os arquivos Gradle/Kotlin/Manifest podem ser escritos no workspace, porém **a compilação do APK (`./gradlew assembleDebug`) e os testes em aparelho real não podem ser executados aqui** sem um ambiente Android SDK/JDK/NDK (ex.: Android Studio local ou runner CI com SDK 35/37 + NDK). Não será simulado build ou resultado de APK sem evidência real.

## 2. Riscos de Arquitetura e Hardware (Galaxy A17 4G — 4 GB RAM)
1. **Memória física limitada (4 GB RAM):** Executar Stable Diffusion 1.5 em CPU (`PipelineSd15Cpu`) pode causar `OutOfMemoryError` ou encerramento pelo LMK do Android se houver outro motor pesado carregado simultaneamente. Mitigação: `EngineResourceManager` com trava exclusiva e resolução inicial baixa para medição real.
2. **Tempo e aquecimento em CPU:** Não há garantia prévia de geração em poucos segundos ou em `512x512`. Os limites reais precisam de benchmark no `SM-A175F`.
3. **Ausência de pesos de modelos nos repositórios:** Nem os pesos SD 1.5 nem todos os pesos TFLite/ONNX de segmentação (MoveNet, U2Net, Hair/Multiclass) acompanham os repositórios importados. Precisam ser obtidos legalmente e validados em formato/licença separadamente.
4. **Incompatibilidade do MediaPipe Python desktop:** `STUDIO` usa `mediapipe==0.10.14` (wheel desktop), incompatível com build Android direto via `python-for-android`. A segmentação no NexaForge deve usar runtime nativo Android (AAR MediaPipe Tasks / LiteRT / TFLite / ONNX Runtime Android) validado no dispositivo.
5. **Conflito de licenças não comerciais:** `local-dream` (`CC BY-NC 4.0`) e `MagicWX` (`PolyForm Noncommercial 1.0.0`) proíbem uso comercial sem autorização específica, e o módulo `Vitrine de Veículos` tem finalidade comercial. Antes de distribuir ou combinar esses módulos comercialmente, é obrigatória revisão jurídica ou substituição limpa dos componentes não comerciais.
6. **Divergência de `minSdk` nos projetos de referência:** `MagicWX` usa `minSdk = 24` e `local-dream` usa `minSdk = 28` (com `compileSdk = 37`). O `NexaForgeStudio` precisará definir `minSdk`/`compileSdk`/`targetSdk` compatíveis com as bibliotecas nativas escolhidas na Etapa 1.
