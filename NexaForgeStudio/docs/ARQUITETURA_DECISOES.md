# Decisões de Arquitetura — NexaForge Studio

Data: 03/12/2026 (Etapa 0 — Preparação)

## 1. Plataforma e Arquitetura-Alvo
- **Stack principal:** Projeto Android nativo novo em **Kotlin + Jetpack Compose**, com arquitetura em camadas isoladas (`UI -> ViewModel -> UseCase -> Repository/Coordinator -> Engine Interface -> Adapter/JNI -> Native C++/MNN`).
- **Package ID definido:** `com.nexaforge.studio` (identidade própria, sem reutilizar IDs de `local-dream` ou `MagicWX`).
- **Rejeição de empacotamento híbrido direto:** Não incorporar a interface React/Vite nem Kivy dentro do APK principal. Motores matemáticos/geométricos de `STUDIO` só serão portados ou isolados se houver compatibilidade comprovada em runtime Android.

## 2. Política de Execução em Dispositivo-Alvo
- **Dispositivo informado:** Samsung Galaxy A17 4G (`SM-A175F`), Android 16, **4 GB de RAM física** (RAM Plus não é contabilizada como RAM física).
- **Exclusividade de motor pesado (`EngineResourceManager`):** Apenas um motor pesado de IA ativo por vez. Descarregar modelos e buffers antes de trocar de etapa ou ao sair.
- **Serviço isolado de geração:** O processo nativo de geração (`MNN/Stable Diffusion`) deve rodar isolado da UI com estados explícitos (`STOPPED`, `STARTING`, `READY`, `GENERATING`, `ERROR`).

## 3. Fluxo Obrigatório de Seleção em Duas IAs e Geração
1. **Importar foto -> Editor de Imagem:** O antigo atalho chamado `"Backup"` na interface principal passa a abrir o **Editor de Imagem** como tela independente. O backup real do sistema permanece exclusivamente em `Configurações > Segurança e versões > Backups`.
2. **IA 1 (Seleção Inicial):** Produz `SelectionPackage` (máscaras de pessoa, rosto, cabelo, roupa, corpo/partes, cena, landmarks, confiança e regiões não identificadas).
3. **Ajuste Manual:** Pincel, borracha, bloqueio de região, expandir/contrair e suavização.
4. **IA 2 (Refinamento Opcional):** Recebe `SelectionPackage` e devolve outro `SelectionPackage` versionado. **Proibido chamar o gerador de imagem nesta etapa.**
5. **Aprovação e Geração:** `GenerateImageUseCase` só executa quando `approved == true` (se houver seleção).
6. **Prompt Studio:** Suporte a prompt positivo, negativo e edição visual de pesos em palavra/trecho selecionado (`(trecho:peso)` com passo `0.1`, mantendo desfazer/refazer).

## 4. Módulos Obrigatórios Adicionais
- **Central de Personalização:** Catálogo por módulo, editor com diff, histórico de versões, rollback, validação e distinção explícita entre `salvo`, `validado`, `compilado` e `aplicado` (código nativo Kotlin/C++ exige novo build de APK).
- **Gerenciador de Restrições:** Separação estrita entre regras próprias configuráveis (`Familiar`, `Cinematográfico`, `Documentário`, `Personalizado`), filtros de terceiros e salvaguardas legais/essenciais não removíveis.
- **Vitrine de Veículos:** Módulo independente sem interferir no pipeline de IA e sem misturar dados de clientes com imagens pessoais. Deve conter Entrada/Login, Catálogo, Detalhes com botão exato **"Falar com um de nossos atendentes"** (proibido usar `"falar com a loja"`) e substituir simulação de financiamento por função informativa confirmada (ex.: `"Solicitar avaliação do veículo"` ou `"Agendar visita"`).
