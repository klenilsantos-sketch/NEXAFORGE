# Checklist de Validação — Etapa 2 (Navegação e Design)

Status geral da etapa: **Salvo e validado estaticamente (TOML + verificação de strings/rotas)**; **Compilação APK e teste instrumentado de navegação/rotação pendentes de ambiente Android SDK/JDK/aparelho.**

| Arquivo | Classe / Função | Responsabilidade única | Quem chama | O que chama | Dependências | Tratamento de erro | Testes | Status | Origem / Licença |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `gradle/libs.versions.toml` | Catálogo | Adiciona `material-icons-extended` | `app/build.gradle.kts` | — | Compose BOM 2025.05.00 | — | Validado via `tomllib` | Salvo / Validado TOML | Novo / Próprio |
| `app/build.gradle.kts` | `:app` | Declara dependência de ícones Compose | Gradle | `libs.androidx.compose.material.icons.extended` | Compose | — | — | Salvo | Novo / Próprio |
| `ui/theme/Theme.kt` | `NexaForgeTheme` | Tema minimalista Material 3 (cores, tipografia, formas) | `MainActivity.kt` | `MaterialTheme` | Compose Material 3 | Claro/escuro automático | — | Salvo | Novo / Próprio |
| `navigation/Routes.kt` | `Routes` | IDs de todas as telas e dos 4 destinos principais | `AppNavHost.kt`, `NexaBottomBar.kt` | — | Kotlin stdlib | — | `RoutesTest.kt` | Salvo | Novo / Próprio |
| `ui/components/NexaScreenScaffold.kt` | `NexaScreenScaffold`, `TaskStatusStrip`, `EmptyStageTwoBody` | TopAppBar com Voltar, Ajuda contextual, Três pontos e faixa de estado | Todas as telas | `AlertDialog`, `DropdownMenu`, `Scaffold` | Compose Material 3 | Diálogo de descarte se `hasUnsavedChanges=true` | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `ui/components/NexaBottomBar.kt` | `NexaBottomBar` | Barra inferior com 4 destinos (`Início`, `Editor`, `Veículos`, `Config.`) | `AppNavHost.kt` | `Routes` | Compose Material 3 | — | `RoutesTest.kt`, `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `navigation/AppNavHost.kt` | `AppNavHost` | Grafo completo de navegação das 12 rotas separadas | `MainActivity.kt` | Todas as telas `feature/*` | Navigation Compose | `launchSingleTop`, `restoreState` | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/home/HomeScreen.kt` | `HomeScreen` | Home limpa com ações principais e menu de 3 pontos | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/editor/ImageEditorScreen.kt` | `ImageEditorScreen` | Tela independente de Editor de imagem (antigo atalho Backup) | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | — | Salvo | Novo / Próprio |
| `feature/selection/SelectionScreen.kt` | `SelectionScreen` | Tela vazia de Seleção (IA 1) + ferramentas manuais | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | — | Salvo | Novo / Próprio |
| `feature/refinement/RefinementScreen.kt` | `RefinementScreen` | Tela vazia de Refinamento (IA 2) sem geração | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | — | Salvo | Novo / Próprio |
| `feature/generation/GenerationScreen.kt` | `GenerationScreen` | Tela vazia de Geração com botão bloqueado até Etapa 7/10 | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | Botão `Gerar` desabilitado sem backend | — | Salvo | Novo / Próprio |
| `feature/prompt/PromptStudioScreen.kt` | `PromptStudioScreen` | Tela vazia do Prompt Studio | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | — | Salvo | Novo / Próprio |
| `feature/vehicles/VehicleHomeScreen.kt` | `VehicleHomeScreen` | Entrada da Vitrine de veículos isolada da IA | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/vehicles/VehicleDetailsScreen.kt` | `VehicleDetailsScreen` | Detalhes com botão exato `"Falar com um de nossos atendentes"` | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | Sem simulação de financiamento / sem link fictício | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/history/HistoryScreen.kt` | `HistoryScreen` | Tela vazia de Histórico | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/settings/SettingsScreen.kt` | `SettingsScreen`, `SettingsBackupsScreen` | Configurações + sub-tela dedicada de Backups reais e acesso à Central | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `feature/customization/CustomizationScreen.kt` | `CustomizationScreen` | Tela vazia da Central de Personalização | `AppNavHost.kt` | `NexaScreenScaffold` | Compose | — | — | Salvo | Novo / Próprio |
