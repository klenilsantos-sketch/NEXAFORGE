# Inventário de Licenças de Terceiros — Etapa 7 (Backend MNN / SD 1.5)

Este documento preserva os avisos de origem, hashes SHA-256 e restrições de licença dos componentes integrados na Etapa 7 do **NexaForge Studio**, conforme regra obrigatória dos Manuais 1 e 2.

## 1. Binários e Assets Empacotados

| Artefato em `NexaForgeStudio/` | Origem real no workspace | SHA-256 | Licença de origem |
| --- | --- | --- | --- |
| `app/src/main/jniLibs/arm64-v8a/libMNN.so` | `imported/MagicWX/app/src/main/jniLibs/arm64-v8a/libMNN.so` | `7c1e7e2eeaf2541276dcc51a97147c0048d9f7e5e3bac0ee4194aae703676044` | `PolyForm Noncommercial 1.0.0` (upstream MNN é Apache-2.0; pacote binário distribuído via `MagicWX` / `local-dream`) |
| `app/src/main/jniLibs/arm64-v8a/libstable_diffusion_core.so` | `imported/MagicWX/app/src/main/jniLibs/arm64-v8a/libstable_diffusion_core.so` | `6084236fe46585e9c34f949e32271a6094f786ecd6eee17044905c80af02b61d` | `CC BY-NC 4.0` (`local-dream`) / `PolyForm Noncommercial 1.0.0` (`MagicWX`) |
| `app/src/main/assets/mnn_sd15_tokenizer/tokenizer.mtok` | `imported/MagicWX/app/src/main/assets/mnn_sd15_tokenizer/tokenizer.mtok` | `9167267c14bbb6cfc42bfb92dfd5820ab376630b8dece081c5a78e1ecec15628` | `CC BY-NC 4.0` / `PolyForm Noncommercial 1.0.0` |

## 2. Linhagem de Arquitetura e Protocolo

- `domain/model/GenerationModels.kt` (`LocalDreamWireProtocol`): contrato HTTP/SSE compatível com `imported/local-dream` (`CC BY-NC 4.0`) e `imported/MagicWX` (`PolyForm Noncommercial 1.0.0`).
- `service/ImageBackendService.kt` e `engine/generation/MnnGenerationAdapter.kt`: inspirados na separação de responsabilidades observada em `MagicWX` (`ImageBackendService` vs `ImageGenerationService`) e `local-dream` (`BackendService` vs `RemoteApiClient`).

## 3. Aviso Legal Obrigatório

- **Uso não comercial / bloqueio para distribuição comercial:** Os arquivos de origem `local-dream` (`LICENSE`: `CC BY-NC 4.0`) e `MagicWX` (`LICENSE`: `PolyForm Noncommercial 1.0.0`, apesar de menções pontuais a MIT no README) **não autorizam publicação comercial nem redistribuição irrestrita**.
- **Pesos SD 1.5 ausentes:** Nenhum peso completo `.mnn` de UNet, CLIP ou VAE foi copiado ou embutido no APK. Modelos baixados ou instalados pelo usuário possuem licenças independentes (ex.: CreativeML Open RAIL-M) que devem ser verificadas antes de uso ou publicação.
- **Revisão obrigatória:** Antes de publicar o aplicativo ou gerar build de release comercial, estes componentes não comerciais precisam de revisão jurídica e eventual substituição por runtime e modelos com licença comercial compatível.
