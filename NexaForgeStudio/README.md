# NexaForge Studio

Repositório Android nativo (Kotlin + Jetpack Compose) estruturado de forma modular para edição de imagens, segmentação e refinamento de máscaras em duas IAs, geração local com Stable Diffusion (adaptador MNN), Central de Personalização com versionamento e rollback, gerenciamento de restrições e módulo independente de Vitrine de Veículos.

## Estado atual
- **Etapa concluída/em execução:** Etapa 0 — Preparação
- **Escopo desta etapa:** Criação do repositório `NexaForgeStudio/`, árvore inicial de diretórios, documentação técnica, regras de contribuição, inventário real de licenças e backup dos três repositórios originais (`STUDIO`, `local-dream` e `MagicWX`).
- **Código incompatível importado:** Nenhum (conforme regra da Etapa 0).

## Estrutura-alvo do projeto
Baseada no Manual 1 (Seção 4) e Manual 2 (Seção 3):

```text
NexaForgeStudio/
├── README.md
├── CONTRIBUTING.md
├── gradle/
├── app/
│   └── src/
│       └── main/
│           ├── java/com/nexaforge/studio/
│           │   ├── navigation/
│           │   ├── ui/theme/
│           │   ├── feature/
│           │   │   ├── home/
│           │   │   ├── editor/
│           │   │   ├── selection/
│           │   │   ├── refinement/
│           │   │   ├── generation/
│           │   │   ├── prompt/
│           │   │   ├── vehicles/
│           │   │   ├── settings/
│           │   │   └── customization/
│           │   ├── domain/
│           │   │   ├── model/
│           │   │   └── usecase/
│           │   ├── data/
│           │   │   ├── db/
│           │   │   └── repository/
│           │   ├── engine/
│           │   │   ├── segmentation/
│           │   │   ├── generation/
│           │   │   └── orchestration/
│           │   ├── prompt/
│           │   └── customization/
│           ├── cpp/
│           │   └── image_backend/
│           └── assets/
│               └── model_manifests/
└── docs/
    ├── ARQUITETURA_DECISOES.md
    ├── INVENTARIO_LICENCAS.md
    └── RISCOS_E_BLOQUEIOS.md
```

## Compilação nativa no Termux (Android ARM64)
O projeto possui suporte completo para compilação direta em smartphone ARM64 via **Termux** sem PC, preservando o build de CI (`.github/workflows/main.yml` e `codemagic.yaml`). Consulte o guia completo em `docs/TERMUX_BUILD.md`:

```bash
bash scripts/termux_setup_env.sh
./scripts/fetch_native_deps.sh
./scripts/termux_build_native.sh --skip-fetch
./scripts/termux_build_apk.sh --debug
```

## Referências obrigatórias
- `public/assets/aistudio/Manual_NexaForge_Studio_Implementacao_0acf787f.pdf`
- `public/assets/aistudio/Manual_2_NexaForge_Arquitetura_Codigos_88dfaa69.pdf`
- `docs/TERMUX_BUILD.md`
