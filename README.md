# NexaForge Studio & AutoVitrine Nexa (Flutter)

Aplicação **100% convertida para Flutter** na raiz do repositório (`pubspec.yaml`, `lib/`, `assets/`, `test/` e `android/`), preservando integralmente a arquitetura original:

- **Vitrine Comercial de Veículos (`AutoVitrine Nexa`)** completamente isolada da área interna (`vehicle_home`, `vehicle_catalog`, `vehicle_details`, `vehicle_contact`, `vehicle_settings`).
- **Área Interna Técnica (`NexaForge Studio`)** acessada exclusivamente via **Configurações da Loja → Fazer Backup**: `home`, `image_editor`, `selection` (**IA 1**), `refinement` (**IA 2**), `generation` (**6 IAs registradas + 2ª passagem**), `prompt_studio`, `history`, `settings`, `settings_backups` e `customization`.
- **Governança e Restrições**: **Módulo 1** (`GenerationRestrictionsEngine`), **Módulo 2** (`MaskRestrictionsEngine` com selo criptográfico SHA-256) e **Motor Central** (`MotorCentralGeracaoEdicao`) com perfis **Familiar**, **Cinematográfico**, **Documentário** e **Personalizado**.
- **Camada Nativa Android (`android/`)**: integra via `MethodChannel` o código Kotlin/C++/JNI original (`MlKitSegmentationEngine`, `LocalEdgeMattingRefiner` com ONNX `u2net_human_seg`, `ImageBackendService` com `libstable_diffusion_core.so` e `libMNN.so`), além de fallback determinístico em Dart CPU quando executado sem bibliotecas nativas.

## Como compilar e executar

```bash
flutter pub get
flutter analyze
flutter test
flutter run
```

Consulte [`MIGRATION_REPORT.md`](./MIGRATION_REPORT.md) para o relatório completo da conversão.
