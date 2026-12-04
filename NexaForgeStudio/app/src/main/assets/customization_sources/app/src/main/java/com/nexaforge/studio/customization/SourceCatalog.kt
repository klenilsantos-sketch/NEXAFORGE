package com.nexaforge.studio.customization

import java.io.File

enum class SourceModule(val label: String) {
    MOTOR("Motor"),
    INTERFACE("Interface"),
    FUNCOES("Funções"),
    BACKEND("Backend"),
    IA_MODELOS("IA e Modelos")
}

enum class SourceLanguage(val label: String, val extension: String) {
    KOTLIN("Kotlin", "kt"),
    CPP("C++ / CMake", "cpp"),
    PYTHON("Python", "py"),
    JSON("JSON", "json"),
    XML("XML", "xml"),
    TOML("TOML", "toml"),
    RULES("Regras JSON", "json"),
    MARKDOWN("Markdown", "md")
}

enum class ReloadNature(val label: String, val requiresApkRebuild: Boolean) {
    REQUIRES_APK_REBUILD("Requer rebuild do APK", true),
    HOT_EDITABLE_ASSET("Aplicável no workspace sem rebuild", false),
    REFERENCE_ONLY("Referência / documentação", false)
}

enum class ChangeLifecycleStatus(val label: String) {
    SALVO("Salvo"),
    VALIDADO("Validado"),
    COMPILADO("Compilado"),
    APLICADO("Aplicado")
}

data class CatalogFileEntry(
    val relativePath: String,
    val displayName: String,
    val module: SourceModule,
    val language: SourceLanguage,
    val purpose: String,
    val reloadNature: ReloadNature,
    val dependencies: List<String>,
    val callers: List<String>,
    val isProtectedCore: Boolean,
    val defaultContent: String,
    val subtopicTitle: String = "",
    val isUserCreated: Boolean = false
)

object SourceCatalog {

    private val allowedCreatePrefixes = listOf(
        "plugins/",
        "rules/",
        "configs/",
        "docs/",
        "custom/"
    )

    private val blockedPhotoTokens = listOf(
        "nexaforge_projects/",
        "nexaforge_projects\\",
        "content://",
        "file:///sdcard",
        "/dcim/",
        "/pictures/"
    )

    val builtInEntries: List<CatalogFileEntry> = listOf(
        // =========================================================================
        // CATEGORIA 1: MOTOR (15 SUBTÓPICOS EXPLÍCITOS)
        // =========================================================================
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt",
            displayName = "MotorCentralGeracaoEdicao.kt",
            subtopicTitle = "1. Motor Central de Geração e Edição",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Núcleo central único de geração, edição, restrições embutidas, salvaguardas legais e coordenação de motores.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("AiPipelineCoordinator", "ImageGenerationEngine", "MnnModelStore", "SegmentationRepository"),
            callers = listOf("NexaForgeApp.kt", "GenerateImageUseCase.kt", "CustomizationViewModel.kt", "GenerationViewModel.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelStore.kt",
            displayName = "MnnModelStore.kt",
            subtopicTitle = "2. Seleção de Modelos",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Inspeciona pacotes SD 1.5 MNN locais, tokenizer e pesos de codificação/decodificação.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("android.content.Context", "sd15_manifest.json"),
            callers = listOf("MnnGenerationAdapter.kt", "MotorCentralGeracaoEdicao.kt", "MnnModelDownloader.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelStore.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/orchestration/EngineResourceManager.kt",
            displayName = "EngineResourceManager.kt",
            subtopicTitle = "3. Carregamento e Liberação dos Motores",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Garante trava exclusiva entre IA 1, geração SD 1.5 e IA 2 com descarregamento sequencial da RAM.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("kotlinx.coroutines.sync.Mutex"),
            callers = listOf("AiPipelineCoordinator.kt", "RunSelectionUseCase.kt", "RefineSelectionUseCase.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/orchestration/EngineResourceManager.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/generation/GenerationRequestMapper.kt",
            displayName = "GenerationRequestMapper.kt",
            subtopicTitle = "4. TXT2IMG",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Mapeia requisições TXT2IMG/IMG2IMG/INPAINT, aplica redimensionamento seguro de CPU e compara pixels por máscara.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerationRequest", "SelectionPackage", "InpaintBlendUtils"),
            callers = listOf("MotorCentralGeracaoEdicao.kt", "GenerationViewModel.kt", "Ia2PostGenerationEvaluator.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/generation/GenerationRequestMapper.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/generation/MnnGenerationAdapter.kt",
            displayName = "MnnGenerationAdapter.kt",
            subtopicTitle = "5. IMG2IMG",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Adaptador real do backend CPU local MNN para txt2img, img2img e inpaint via protocolo 127.0.0.1.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("MnnModelStore", "ImageBackendService", "InpaintBlendUtils"),
            callers = listOf("MotorCentralGeracaoEdicao.kt", "GenerateImageUseCase.kt", "GenerationViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/generation/MnnGenerationAdapter.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/generation/InpaintBlendUtils.kt",
            displayName = "InpaintBlendUtils.kt",
            subtopicTitle = "6. INPAINT",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Combinação binária/alpha de máscaras aprovadas, inversão para o protocolo nativo e preservação fora da máscara.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SelectionPackage", "RegionMask"),
            callers = listOf("GenerationRequestMapper.kt", "MnnGenerationAdapter.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/generation/InpaintBlendUtils.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/segmentation/MlKitSegmentationEngine.kt",
            displayName = "MlKitSegmentationEngine.kt",
            subtopicTitle = "7. Análise e Seleção de Regiões (IA 1)",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "IA 1 offline: executa ML Kit Selfie, Pose e Face e correlaciona os pedidos do prompt com regiões detectadas ou ausentes.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("ML Kit Selfie/Pose/Face", "PrivateImageStorage", "SelectionPackage"),
            callers = listOf("SegmentationRepository.kt", "MotorCentralGeracaoEdicao.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/segmentation/MlKitSegmentationEngine.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/segmentation/SegmentationRepository.kt",
            displayName = "SegmentationRepository.kt",
            subtopicTitle = "8. Criação de Máscaras",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Persiste máscaras PNG geradas pela IA 1, histórico de pincel/borracha manual, bloqueios e snapshots.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SegmentationEngine", "ProjectRepository", "MaskOperations"),
            callers = listOf("RunSelectionUseCase.kt", "SelectionViewModel.kt", "MotorCentralGeracaoEdicao.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/segmentation/SegmentationRepository.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/segmentation/MaskOperations.kt",
            displayName = "MaskOperations.kt",
            subtopicTitle = "9. Validação e Aprovação das Máscaras",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Operações geométricas determinísticas de pincel, suavização, expansão, contração e validação de cobertura.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SelectionModels"),
            callers = listOf("SegmentationRepository.kt", "LocalEdgeMattingRefiner.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/segmentation/MaskOperations.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/orchestration/Ia2PostGenerationEvaluator.kt",
            displayName = "Ia2PostGenerationEvaluator.kt",
            subtopicTitle = "10. Refinamento da IA 2",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "2ª IA pós-geração: compara saída com original/prompts/máscaras, aprova quando adequado ou executa 2ª passagem real.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerateImageUseCase", "GenerationRequestMapper"),
            callers = listOf("GenerationViewModel.kt", "NexaForgeApp.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/orchestration/Ia2PostGenerationEvaluator.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/prompt/PromptWeightEditor.kt",
            displayName = "PromptWeightEditor.kt",
            subtopicTitle = "11. Gerenciamento de Prompts",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Parser e editor de pesos `(termo:1.2)` em prompts positivos e geração do resumo de pesos.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = emptyList(),
            callers = listOf("PromptStudioViewModel.kt", "GenerationViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/prompt/PromptWeightEditor.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/domain/model/GenerationModels.kt",
            displayName = "GenerationModels.kt",
            subtopicTitle = "12. Parâmetros de Geração",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Modelos, limites estritos de CPU (steps, CFG, resolução, scheduler) e perfis mensuráveis de geração.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SelectionPackage"),
            callers = listOf("MotorCentralGeracaoEdicao.kt", "GenerationViewModel.kt", "MnnGenerationAdapter.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/domain/model/GenerationModels.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/orchestration/AiPipelineCoordinator.kt",
            displayName = "AiPipelineCoordinator.kt",
            subtopicTitle = "13. Gerenciamento de Memória",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Coordena memória física (4 GB RAM), estágios do pipeline e bloqueio obrigatório quando seleção não foi aprovada.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("EngineResourceManager", "SelectionPackage"),
            callers = listOf("MotorCentralGeracaoEdicao.kt", "GenerateImageUseCase.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/engine/orchestration/AiPipelineCoordinator.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/domain/usecase/GenerateImageUseCase.kt",
            displayName = "GenerateImageUseCase.kt",
            subtopicTitle = "14. Salvamento dos Resultados",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Caso de uso que delega obrigatoriamente toda execução ao Motor Central de Geração e Edição.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("MotorCentralGeracaoEdicao", "AiPipelineCoordinator", "ImageGenerationEngine"),
            callers = listOf("GenerationViewModel.kt", "Ia2PostGenerationEvaluator.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/domain/usecase/GenerateImageUseCase.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/service/ImageBackendService.kt",
            displayName = "ImageBackendService.kt",
            subtopicTitle = "15. Tratamento de Erros",
            module = SourceModule.MOTOR,
            language = SourceLanguage.KOTLIN,
            purpose = "Serviço foreground do backend nativo MNN, coleta logs de processo e trata encerramentos/falhas de runtime.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("BackendRuntimeBus", "Android Service"),
            callers = listOf("AndroidManifest.xml", "MnnGenerationAdapter.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real app/src/main/java/com/nexaforge/studio/service/ImageBackendService.kt"
        ),

        // =========================================================================
        // CATEGORIA 2: INTERFACE
        // =========================================================================
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/home/HomeScreen.kt",
            displayName = "HomeScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Tela inicial interna do NexaForge Studio com gerenciamento de projetos e resumo nativo.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("NexaScreenScaffold", "ProjectRecord"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real HomeScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/editor/ImageEditorScreen.kt",
            displayName = "ImageEditorScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Interface do editor isolado de importação, recorte, rotação e exportação.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("ImageEditorViewModel", "NexaScreenScaffold"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real ImageEditorScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationScreen.kt",
            displayName = "GenerationScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Interface de geração TXT2IMG/IMG2IMG/INPAINT, comparador de resultados e acionamento da 2ª IA.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerationUiState", "Ia2Decision"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real GenerationScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/selection/SelectionScreen.kt",
            displayName = "SelectionScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Interface da IA 1 com visualização de máscaras, marcos anatômicos, pincel, borracha e aprovação.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SelectionUiState", "BrushStrokePoint"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real SelectionScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/refinement/RefinementScreen.kt",
            displayName = "RefinementScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Comparador de refinamento de bordas antes/depois e confirmação da seleção.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("RefinementViewModel"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real RefinementScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/settings/SettingsScreen.kt",
            displayName = "SettingsScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Configurações gerais do estúdio, permissões e tela real de snapshots/backups com SHA-256.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("AndroidPermissionsHelper", "UserPreferences"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real SettingsScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleSettingsScreen.kt",
            displayName = "VehicleSettingsScreen.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Configurações isoladas da vitrine de veículos e acesso via Fazer Backup.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("VehicleShowcaseUiState"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real VehicleSettingsScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/ui/components/NexaScreenScaffold.kt",
            displayName = "NexaScreenScaffold.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Scaffold padrão com barra superior, botão ajuda e faixa visual de estado de tarefa.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("Material3"),
            callers = listOf("Telas do NexaForge Studio"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real NexaScreenScaffold.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/ui/components/NexaBottomBar.kt",
            displayName = "NexaBottomBar.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Navegação inferior separada para a Loja de Veículos e para a área técnica interna.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("Routes"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real NexaBottomBar.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/ui/components/DiagnosticReportDialog.kt",
            displayName = "DiagnosticReportDialog.kt",
            module = SourceModule.INTERFACE,
            language = SourceLanguage.KOTLIN,
            purpose = "Caixa global de relatório de erros e falhas de execução com 5 campos explicativos e botão de copiar.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("AppDiagnosticsCenter", "Material3", "LocalClipboardManager"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real DiagnosticReportDialog.kt"
        ),

        // =========================================================================
        // CATEGORIA 3: FUNÇÕES
        // =========================================================================
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/image_processing/ImageImportAndEditProcessor.kt",
            displayName = "ImageImportAndEditProcessor.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Decodificação EXIF, reorientação, recorte por proporção, rotação e salvamento em PNG privado.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("ExifInterface", "PrivateImageStorage"),
            callers = listOf("ImageEditorViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real ImageImportAndEditProcessor.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/history/HistoryScreen.kt",
            displayName = "HistoryScreen.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Visualização e limpeza do histórico local de gerações persistido no Room.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerationHistoryRecord"),
            callers = listOf("AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real HistoryScreen.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/data/repository/ProjectRepository.kt",
            displayName = "ProjectRepository.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Repositório unificado de projetos, histórico Room e preferências DataStore.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("ProjectDao", "AppPreferencesStore", "PrivateImageStorage"),
            callers = listOf("StudioDataViewModel.kt", "ImageEditorViewModel.kt", "SelectionViewModel.kt", "GenerationViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real ProjectRepository.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/core/storage/PrivateImageStorage.kt",
            displayName = "PrivateImageStorage.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Persistência privada de imagens, máscaras, saídas de geração e exportação para MediaStore.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("MediaStore", "Bitmap.compress"),
            callers = listOf("MlKitSegmentationEngine.kt", "MnnGenerationAdapter.kt", "ImageEditorViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real PrivateImageStorage.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/editor/ImageEditorViewModel.kt",
            displayName = "ImageEditorViewModel.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Gerenciamento de histórico undo/redo, recorte e exportação do Editor de Imagem.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("ImageImportAndEditProcessor", "ProjectRepository"),
            callers = listOf("MainActivity.kt", "AppNavHost.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real ImageEditorViewModel.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/domain/usecase/RunSelectionUseCase.kt",
            displayName = "RunSelectionUseCase.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Orquestra execução exclusiva da IA 1 com correlação do prompt ativo e aprovação de seleção.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("EngineResourceManager", "SegmentationRepository"),
            callers = listOf("SelectionViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real RunSelectionUseCase.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/domain/usecase/RefineSelectionUseCase.kt",
            displayName = "RefineSelectionUseCase.kt",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.KOTLIN,
            purpose = "Orquestra refinamento geométrico/local da seleção na etapa de pré-geração.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("EngineResourceManager", "SegmentationRepository"),
            callers = listOf("RefinementViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real RefineSelectionUseCase.kt"
        ),
        CatalogFileEntry(
            relativePath = "scripts/python/cpu_post_filter_reference.py",
            displayName = "cpu_post_filter_reference.py",
            module = SourceModule.FUNCOES,
            language = SourceLanguage.PYTHON,
            purpose = "Script Python compatível de referência para validação geométrica e comparação de máscara.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("json", "math"),
            callers = listOf("Central de Personalização"),
            isProtectedCore = false,
            defaultContent = """
                # Script compativel de referencia (sem runtime Python embarcado no APK principal)
                def validar_faixa_peso(peso: float) -> float:
                    return max(0.1, min(2.0, round(float(peso), 1)))
            """.trimIndent()
        ),

        // =========================================================================
        // CATEGORIA 4: BACKEND
        // =========================================================================
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/customization/PatchRepository.kt",
            displayName = "PatchRepository.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Gerencia rascunhos, backups automáticos, hashes SHA-256, rollback e export/import de patches.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SourceCatalog", "CodeChangeValidator", "java.security.MessageDigest"),
            callers = listOf("CustomizationViewModel.kt", "NexaForgeApp.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real PatchRepository.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/customization/SourceCatalog.kt",
            displayName = "SourceCatalog.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Catálogo das 5 categorias, 15 subtópicos do Motor, proteção do núcleo e filtro de travessia de caminho.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = emptyList(),
            callers = listOf("PatchRepository.kt", "CodeChangeValidator.kt", "CustomizationScreen.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real SourceCatalog.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/customization/CodeChangeValidator.kt",
            displayName = "CodeChangeValidator.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Validador sintático multi-linguagem (Kotlin/C++/Python/JSON/XML/TOML), diff unificado e guarda de salvaguardas.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SourceCatalog"),
            callers = listOf("PatchRepository.kt", "CustomizationViewModel.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real CodeChangeValidator.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/cpp/nexaforge_jni.cpp",
            displayName = "nexaforge_jni.cpp",
            module = SourceModule.BACKEND,
            language = SourceLanguage.CPP,
            purpose = "Bridge JNI nativa (arm64-v8a) com parser C++ de pesos e mapa de distância Chamfer para bordas de máscara.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("jni.h", "PromptProcessor.hpp", "CMakeLists.txt"),
            callers = listOf("NexaForgeApp.kt", "LocalEdgeMattingRefiner.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real nexaforge_jni.cpp"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/cpp/image_backend/PromptProcessor.hpp",
            displayName = "PromptProcessor.hpp",
            module = SourceModule.BACKEND,
            language = SourceLanguage.CPP,
            purpose = "Header C++ adaptador do local-dream para divisão e escalonamento de pesos em prompts CLIP.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("string", "vector"),
            callers = listOf("nexaforge_jni.cpp"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real PromptProcessor.hpp"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/cpp/CMakeLists.txt",
            displayName = "CMakeLists.txt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.CPP,
            purpose = "Configuração de build CMake para biblioteca nativa nexaforge_native.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("nexaforge_jni.cpp"),
            callers = listOf("app/build.gradle.kts"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real CMakeLists.txt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/NexaForgeApp.kt",
            displayName = "NexaForgeApp.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Application principal, injeção do MotorCentralGeracaoEdicao, repositórios e carregamento JNI.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("NexaDatabase", "AppPreferencesStore", "MotorCentralGeracaoEdicao", "PatchRepository"),
            callers = listOf("AndroidManifest.xml", "MainActivity.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real NexaForgeApp.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/core/diagnostics/AppDiagnosticsCenter.kt",
            displayName = "AppDiagnosticsCenter.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Central de diagnóstico de erros, falhas silenciosas, exceções não tratadas e relatórios copiáveis em 5 seções.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("JSONObject", "StateFlow"),
            callers = listOf("NexaForgeApp.kt", "MotorCentralGeracaoEdicao.kt", "MnnGenerationAdapter.kt", "ImageBackendService.kt", "ViewModels"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real AppDiagnosticsCenter.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/data/db/Entities.kt",
            displayName = "Entities.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Entidades Room locais para projetos e histórico de gerações.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("androidx.room.Entity"),
            callers = listOf("NexaDatabase.kt", "ProjectDao.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real Entities.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/data/db/NexaDatabase.kt",
            displayName = "NexaDatabase.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Banco Room local privado sem sincronização em nuvem.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("Entities", "ProjectDao"),
            callers = listOf("NexaForgeApp.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real NexaDatabase.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/data/db/ProjectDao.kt",
            displayName = "ProjectDao.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "DAO SQL do Room para consulta e atualização de projetos e histórico.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("Entities"),
            callers = listOf("ProjectRepository.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real ProjectDao.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/data/preferences/AppPreferencesStore.kt",
            displayName = "AppPreferencesStore.kt",
            module = SourceModule.BACKEND,
            language = SourceLanguage.KOTLIN,
            purpose = "Preferências persistidas localmente com DataStore (histórico, prompts, privacidade, perfil 4 GB).",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("DataStore Preferences"),
            callers = listOf("ProjectRepository.kt", "StudioDataViewModel.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real AppPreferencesStore.kt"
        ),
        CatalogFileEntry(
            relativePath = "gradle/libs.versions.toml",
            displayName = "libs.versions.toml",
            module = SourceModule.BACKEND,
            language = SourceLanguage.TOML,
            purpose = "Catálogo de versões Gradle (Compose, Room, DataStore, ML Kit, Coroutines).",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("build.gradle.kts"),
            callers = listOf("app/build.gradle.kts"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real gradle/libs.versions.toml"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/res/xml/network_security_config.xml",
            displayName = "network_security_config.xml",
            module = SourceModule.BACKEND,
            language = SourceLanguage.XML,
            purpose = "Permite tráfego HTTP local restrito exclusivamente a 127.0.0.1 e localhost (loopback IPC MNN).",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("AndroidManifest.xml"),
            callers = listOf("MnnGenerationAdapter.kt", "ImageBackendService.kt"),
            isProtectedCore = true,
            defaultContent = "// Carregado do asset real network_security_config.xml"
        ),

        // =========================================================================
        // CATEGORIA 5: IA E MODELOS
        // =========================================================================
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelDownloader.kt",
            displayName = "MnnModelDownloader.kt",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.KOTLIN,
            purpose = "Catálogo gratuito (xororz/sd-mnn no Hugging Face) e download verificado para armazenamento local.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("MnnModelStore"),
            callers = listOf("GenerationViewModel.kt", "NexaForgeApp.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real MnnModelDownloader.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/assets/model_manifests/sd15_manifest.json",
            displayName = "sd15_manifest.json",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.JSON,
            purpose = "Manifesto de pesos esperados e requisitos de hardware/RAM para o motor SD 1.5 MNN em arm64-v8a CPU.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("MnnModelStore.kt"),
            callers = listOf("MnnModelStore.kt", "MnnGenerationAdapter.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real sd15_manifest.json"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/assets/model_manifests/segmentation_manifest.json",
            displayName = "segmentation_manifest.json",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.JSON,
            purpose = "Manifesto dos modelos offline da IA 1 (ML Kit embutido) e modelos opcionais (hair/multiclass/u2net).",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("MlKitSegmentationEngine.kt"),
            callers = listOf("MlKitSegmentationEngine.kt", "LocalEdgeMattingRefiner.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real segmentation_manifest.json"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/segmentation/LocalEdgeMattingRefiner.kt",
            displayName = "LocalEdgeMattingRefiner.kt",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.KOTLIN,
            purpose = "Refinador local de bordas com mapa Chamfer C++/JNI integrado ao algoritmo de matting de borda.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("NexaForgeApp JNI", "MaskOperations", "PrivateImageStorage"),
            callers = listOf("SegmentationRepository.kt", "NexaForgeApp.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real LocalEdgeMattingRefiner.kt"
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationViewModel.kt",
            displayName = "GenerationViewModel.kt",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.KOTLIN,
            purpose = "Controla perfis CPU mensuráveis, seleção de modelo local, leitura real de RAM física e 2ª passagem da IA 2.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerateImageUseCase", "MotorCentralGeracaoEdicao", "Ia2PostGenerationEvaluator"),
            callers = listOf("MainActivity.kt", "AppNavHost.kt", "GenerationScreen.kt"),
            isProtectedCore = false,
            defaultContent = "// Carregado do asset real GenerationViewModel.kt"
        ),
        CatalogFileEntry(
            relativePath = "rules/nexaforge_rules.json",
            displayName = "nexaforge_rules.json",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.RULES,
            purpose = "Políticas configuráveis de operação e preservação em JSON aplicadas pelo workspace.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("MotorCentralGeracaoEdicao.kt", "CodeChangeValidator.kt"),
            callers = listOf("CustomizationScreen.kt", "MotorCentralGeracaoEdicao.kt"),
            isProtectedCore = false,
            defaultContent = """
                {
                  "activeProfile": "Familiar",
                  "version": 1,
                  "editableRules": {
                    "preserveLockedRegions": true,
                    "requireExifOrientationFix": true,
                    "excludePersonalPhotosFromCodeExports": true
                  }
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "rules/safeguards_core.json",
            displayName = "safeguards_core.json",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.RULES,
            purpose = "Salvaguardas legais e de integridade do Motor Central (somente leitura contra remoção).",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("MotorCentralGeracaoEdicao.kt", "AiPipelineCoordinator.kt", "PatchRepository.kt"),
            callers = listOf("CustomizationScreen.kt", "MotorCentralGeracaoEdicao.kt"),
            isProtectedCore = true,
            defaultContent = """
                {
                  "immutableSafeguards": [
                    "require_explicit_selection_approval_before_generation",
                    "block_path_traversal_on_patch_and_storage",
                    "preserve_automatic_backup_before_apply",
                    "exclude_personal_photos_from_code_exports"
                  ],
                  "legalSafeguardsEditable": false
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "docs/ARQUITETURA_DECISOES.md",
            displayName = "ARQUITETURA_DECISOES.md",
            module = SourceModule.IA_MODELOS,
            language = SourceLanguage.MARKDOWN,
            purpose = "Documentação de arquitetura, dispositivo-alvo (Galaxy A17 4G / 4 GB RAM) e fluxo IA 1 -> Geração -> IA 2.",
            reloadNature = ReloadNature.REFERENCE_ONLY,
            dependencies = emptyList(),
            callers = listOf("CustomizationScreen.kt"),
            isProtectedCore = false,
            defaultContent = """
                # Decisões de Arquitetura — NexaForge Studio

                - Dispositivo-alvo: Samsung Galaxy A17 4G (4 GB RAM física; RAM Plus excluída).
                - Núcleo único: MotorCentralGeracaoEdicao.kt com restrições integradas.
                - Pipeline obrigatório: IA 1 -> Ajuste manual / IA 2 -> Aprovação explícita -> Geração -> Avaliação/Refinamento IA 2.
                - Salvo ≠ Validado ≠ Compilado ≠ Aplicado.
            """.trimIndent()
        )
    )

    fun normalizeRelativePath(rawPath: String): String {
        val cleaned = rawPath.trim().replace('\\', '/').trimStart('/')
        require(cleaned.isNotBlank()) { "Caminho relativo vazio." }
        require(!cleaned.contains('\u0000')) { "Caminho contém caractere nulo inválido." }
        val segments = cleaned.split('/')
        require(segments.none { it.isBlank() || it == "." || it == ".." }) {
            "Caminho inválido ou tentativa de travessia bloqueada: $rawPath"
        }
        return segments.joinToString("/")
    }

    fun resolveSafeWorkspaceFile(workspaceRoot: File, rawRelativePath: String): File {
        val normalized = normalizeRelativePath(rawRelativePath)
        val rootCanonical = workspaceRoot.canonicalFile
        val target = File(rootCanonical, normalized).canonicalFile
        val rootPrefix = rootCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (target.path != rootCanonical.path && !target.path.startsWith(rootPrefix)) {
            throw SecurityException("Tentativa de acesso fora da raiz permitida: $rawRelativePath")
        }
        return target
    }

    fun validateCreationPath(rawRelativePath: String): String {
        val normalized = normalizeRelativePath(rawRelativePath)
        require(allowedCreatePrefixes.any { normalized.startsWith(it) }) {
            "Novos arquivos/funções devem ficar em ${allowedCreatePrefixes.joinToString(", ")}."
        }
        return normalized
    }

    fun containsBlockedPersonalPhotoReference(content: String): Boolean {
        val lower = content.lowercase()
        return blockedPhotoTokens.any { lower.contains(it) }
    }

    fun canSafelyDelete(entry: CatalogFileEntry): Pair<Boolean, String> {
        if (entry.isProtectedCore) {
            return false to "Arquivo protegido do núcleo (${entry.displayName}) não pode ser excluído."
        }
        if (!entry.isUserCreated) {
            return false to "Arquivos estruturais do catálogo base não devem ser excluídos; use Edição + Rollback."
        }
        val criticalCallers = entry.callers.filter { caller ->
            caller.contains("NexaForgeApp") ||
                caller.contains("AndroidManifest") ||
                caller.contains("AiPipelineCoordinator") ||
                caller.contains("MotorCentralGeracaoEdicao") ||
                caller.contains("PatchRepository")
        }
        if (criticalCallers.isNotEmpty()) {
            return false to "Arquivo referenciado por componentes críticos (${criticalCallers.joinToString()})."
        }
        return true to "Exclusão segura permitida após backup automático."
    }

    fun inferLanguage(relativePath: String): SourceLanguage {
        val lower = relativePath.lowercase()
        return when {
            lower.endsWith(".kt") || lower.endsWith(".kts") -> SourceLanguage.KOTLIN
            lower.endsWith(".cpp") || lower.endsWith(".hpp") || lower.endsWith(".h") || lower.endsWith("cmakelists.txt") -> SourceLanguage.CPP
            lower.endsWith(".py") -> SourceLanguage.PYTHON
            lower.endsWith(".xml") -> SourceLanguage.XML
            lower.endsWith(".toml") -> SourceLanguage.TOML
            lower.endsWith(".md") -> SourceLanguage.MARKDOWN
            lower.startsWith("rules/") && lower.endsWith(".json") -> SourceLanguage.RULES
            lower.endsWith(".json") -> SourceLanguage.JSON
            else -> SourceLanguage.MARKDOWN
        }
    }

    fun inferModule(relativePath: String, language: SourceLanguage): SourceModule {
        val lower = relativePath.lowercase()
        return when {
            language == SourceLanguage.PYTHON || lower.startsWith("plugins/") -> SourceModule.FUNCOES
            language == SourceLanguage.KOTLIN && (lower.contains("/engine/") || lower.contains("/prompt/")) -> SourceModule.MOTOR
            language == SourceLanguage.KOTLIN && lower.contains("/feature/") -> SourceModule.INTERFACE
            language == SourceLanguage.KOTLIN || language == SourceLanguage.CPP || language == SourceLanguage.TOML || language == SourceLanguage.XML -> SourceModule.BACKEND
            language == SourceLanguage.RULES || lower.startsWith("rules/") || language == SourceLanguage.JSON || lower.startsWith("configs/") || lower.startsWith("docs/") -> SourceModule.IA_MODELOS
            else -> SourceModule.FUNCOES
        }
    }
}
