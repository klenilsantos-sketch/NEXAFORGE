# NexaForge Studio

Aplicação Android nativa (`NexaForgeStudio/`, Kotlin + Jetpack Compose + NDK/MNN CPU) acompanhada do ambiente Web/Node local (`server.ts` + `src/`) para gerenciamento, testes e execução CPU offline via ONNX Runtime.

## Estrutura do repositório no GitHub

- `NexaForgeStudio/` — Projeto Android Gradle completo (APK `arm64-v8a`, bibliotecas nativas C++/JNI `libnexaforge_native.so`, `libMNN.so` e `libstable_diffusion_core.so`).
- `.github/workflows/build-android-apk.yml` — Workflow do GitHub Actions para executar `testDebugUnitTest`, gerar os APKs `debug` e `release` e disponibilizá-los para download.
- `.github/workflows/web-ci.yml` — Workflow de verificação TypeScript e build Vite.
- `scripts/download_local_models.sh` — Script para baixar localmente os pesos ONNX CPU (>100 MB, não versionados no Git).

## Como gerar e baixar o APK no GitHub

1. Envie este repositório para o GitHub (`main` ou `master`).
2. Acesse a aba **Actions** no GitHub e selecione o workflow **Build Android APK (NexaForge Studio)** (ele executa automaticamente a cada `push` ou pode ser iniciado manualmente via **Run workflow**).
3. Ao concluir, baixe o APK em **Artifacts**:
   - `nexaforge-studio-debug-apk` (`app-debug.apk`)
   - `nexaforge-studio-release-apk` (`app-release.apk`)
4. Para publicar uma **GitHub Release** com os APKs anexados automaticamente, crie e envie uma tag de versão (`git tag v1.0.0 && git push origin v1.0.0`).

### Assinatura de Release opcional no GitHub

Sem Secrets extras, o build `release` usa a assinatura debug para permitir instalação direta em aparelhos Android. Para assinar com sua chave de produção, cadastre os seguintes Secrets em **Settings → Secrets and variables → Actions**:

- `ANDROID_KEYSTORE_BASE64` (arquivo `.keystore`/`.jks` codificado em base64)
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

## Compilação local do APK

```bash
cd NexaForgeStudio
chmod +x ./gradlew
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

Os APKs gerados ficam em `NexaForgeStudio/app/build/outputs/apk/`.

## Instalação e execução local do servidor Web/Node

```bash
npm install
bash scripts/download_local_models.sh
npm run dev
```
