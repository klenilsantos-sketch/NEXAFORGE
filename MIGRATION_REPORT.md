# Relatório Completo de Migração para Flutter — NexaForge Studio

Este documento detalha tudo o que foi **mantido integralmente**, como **todas as IAs estão organizadas**, e tudo o que **mudou estruturalmente** na conversão completa do repositório inteiro para **Flutter** na raiz do projeto.

---

## 1. Estrutura Unificada na Raiz do Projeto

O repositório inteiro agora é um projeto Flutter completo na raiz:
- `pubspec.yaml` e `analysis_options.yaml` na raiz;
- `lib/` com toda a UI Material 3, rotas, controladores de estado, Módulos 1 e 2, Motor Central, Prompt Studio e bridges das IAs;
- `assets/images/`, `assets/model_manifests/` e `assets/mnn_sd15_tokenizer/` empacotados diretamente no bundle Flutter;
- `test/` com testes unitários e de widget em Dart (`flutter test`);
- `android/` configurado como runner Flutter (`FlutterActivity` em `MainActivity.kt` + `NexaForgeApp.kt`) **já integrado** ao código nativo Kotlin/C++/JNI original (`CMakeLists.txt`, `localdream/*.hpp`, `libMNN.so`, ML Kit, ONNX Runtime e TensorFlow Lite);
- Arquivos Web/React/Node (`src/`, `server.ts`, `package.json`, `vite.config.ts`, `tsconfig.json`, `index.html`) e duplicatas antigas (`NexaForgeStudio/`, `nexaforge_flutter/`) removidos para deixar o projeto 100% Flutter.

---

## 2. O Que Foi Mantido Igual (Arquitetura, Telas e Restrições)

### 2.1 Isolamento das Duas Áreas e 15 Rotas (`lib/navigation/routes.dart` & `app_router.dart`)
- **Área Pública / Vitrine Comercial (`AutoVitrine Nexa`)** — 5 rotas isoladas:
  1. `vehicle_home` — Banner hero com foto do showroom, atalhos (Carros / Motos) e destaques.
  2. `vehicle_catalog` — Busca textual, filtros por `VehicleCategory`, favoritos e listagem.
  3. `vehicle_details` — Ficha técnica completa, foto principal, galeria local (`image_picker`), opcionais, condições comerciais, agendamento de visita e avaliação de troca.
  4. `vehicle_contact` — Canal oficial configurado e histórico de solicitações comerciais.
  5. `vehicle_settings` — Tagline, exibição de km, canal de atendimento e **porta única de entrada para a Área Interna (`Fazer Backup`)**.
- **Área Interna Técnica (`NexaForge Studio`)** — 10 rotas isoladas:
  6. `home`, 7. `image_editor`, 8. `selection` (**IA 1**), 9. `refinement` (**IA 2**), 10. `generation` (**6 IAs + 2ª passagem**), 11. `prompt_studio`, 12. `history`, 13. `settings`, 14. `settings_backups`, 15. `customization`.

### 2.2 Organização das Restrições (`lib/engine/restrictions/` e `lib/engine/core/`)
- **Módulo 1 (`GenerationRestrictionsEngine`)**: 7 sub-verificações pré-geração e política *fail-open-with-report*.
- **Módulo 2 (`MaskRestrictionsEngine`)**: 7 sub-verificações de máscara (`ia1InitialSelection`, `ia2Refinement`, `preInpaintOrGeneration`, `ia2PostGeneration`), selo criptográfico **SHA-256**, trava de regiões (`locked == true`) e proteção facial/menores.
- **Motor Central (`MotorCentralGeracaoEdicao`)**: 4 perfis (**Familiar**, **Cinematográfico**, **Documentário**, **Personalizado**), 4 salvaguardas imutáveis, transparência de filtros de terceiros, `AdminRestrictionReportsRepository`, `RestrictionsAccessGuard` e `AppDiagnosticsCenter`.

---

## 3. Inventário Completo das IAs (Antes vs. Agora em Flutter)

| IA / Motor | Organização original (Kotlin / C++ / Web) | Organização atual no Flutter (Dart + `android/` nativo) | O que muda se rodar sem C++/Android |
| :--- | :--- | :--- | :--- |
| **IA 1 — Segmentação (Pessoa, Rosto, Cabelo, Roupa, Fundo)** | `MlKitSegmentationEngine.kt` (Google ML Kit Selfie/Pose/Face + TFLite opcional). | `lib/engine/segmentation/segmentation_engine.dart` chama `MethodChannel('com.nexaforge.studio/ia1_segmentation')` conectado ao `MlKitSegmentationEngine.kt` real em `android/`. Em outras plataformas/emuladores sem plugin, usa fallback CPU em Dart (YCbCr + silhueta) gravando PNGs no `PrivateImageStorage`. | No Android com `android/` compilado, continua usando **ML Kit + TFLite** reais. Em Dart puro (sem Android), cai para heurística geométrica/YCbCr em CPU. |
| **IA 2 — Refinamento de Máscaras Pré-Geração** | `LocalEdgeMattingRefiner.kt` (ONNX Runtime com `u2net_human_seg.onnx` + luminância). | `lib/engine/segmentation/mask_refinement_engine.dart` chama `MethodChannel('com.nexaforge.studio/ia2_refiner')` conectado ao `LocalEdgeMattingRefiner.kt` real em `android/`. Em fallback Dart CPU, aplica feathering 3×3 e subtração estrita de regiões com `locked == true`. | No Android nativo continua usando **ONNX `u2net_human_seg.onnx`** (quando instalado). Sem ONNX nativo, usa filtro determinístico 3×3 em Dart CPU. |
| **6 IAs de Geração (`epiCRealism Photo`, `Realistic Vision Hyper`, `Mo-Di Diffusion 3D`, `Redshift 3D Render`, `LaMa Inpaint Neural`, `LCM-Tiny-SD CPU`)** | `ImageBackendService.kt` + `MnnGenerationAdapter.kt` + C++ JNI (`libstable_diffusion_core.so` / `libMNN.so` / SSE `127.0.0.1:18081`). | `SelectableAiProfile.registeredSixAis` em `lib/domain/model/generation_models.dart` + `lib/engine/generation/mnn_generation_adapter.dart` chama `MethodChannel('com.nexaforge.studio/mnn_backend')` → `MnnGenerationAdapter.kt` / `ImageBackendService.kt` + loopback SSE `127.0.0.1:18081`, com fallback CPU em Dart se os pesos `.mnn`/`.onnx` não estiverem baixados. | Os pesos dos modelos (~208 MB a ~4.2 GB) continuam sendo baixados externamente no dispositivo (`MnnModelDownloader.kt` / `scripts/download_local_models.sh`). Sem o binário C++ ARM64 compilado, roda apenas o fallback visual em CPU. |
| **2ª Passagem Pós-Geração (`Ia2PostGenerationEvaluator`)** | `Ia2PostGenerationEvaluator.kt` + `GenerateImageUseCase.kt`. | Integrado em `StudioStateController.runGeneration(isSecondPass: true)` e validado pelos Módulos 1 e 2 (`MaskRestrictionStage.ia2PostGeneration`). | Fluxo idêntico ao original. |

---

## 4. O Que Mudou / Saiu na Conversão para Flutter

1. **Camada de UI e Estado**: Sai Jetpack Compose (Kotlin) e React/Vite (Web); entra **Flutter Material 3 (`lib/`)**.
2. **Edição ao vivo de código-fonte interno (`customization_sources/` / `CodeChangeValidator.kt` / `PatchRepository.kt`)**: Como o Dart no Flutter é compilado em **AOT nativo**, o app não pode recompilar arquivos `.dart` em runtime no celular. A customização em tempo real foi preservada nas regras JSON, perfis, limites numéricos, termos bloqueados e auditoria do `MotorCentralGeracaoEdicao`.
3. **Room (`NexaDatabase.kt`)**: Substituído no Flutter pelo `StudioStateController` + persistência JSON local (`path_provider`) + `sqflite` / `shared_preferences` declarados no `pubspec.yaml`.
4. **Execução no AI Studio**: Como o contêiner do AI Studio executa apenas Node.js (sem Flutter SDK), a conversão completa para a raiz substitui a interface Web pelo projeto Flutter real.
