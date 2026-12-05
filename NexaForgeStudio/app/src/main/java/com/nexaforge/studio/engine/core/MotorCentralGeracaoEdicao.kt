package com.nexaforge.studio.engine.core

import android.content.Context
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.BackendParameterLimits
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.generation.MappedGenerationPayload
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.AiPipelineStage
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.restrictions.AdminModuleFailureDetail
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReport
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReportsRepository
import com.nexaforge.studio.engine.restrictions.GenerationRestrictionsEngine
import com.nexaforge.studio.engine.restrictions.MaskRestrictionStage
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

// =============================================================================
// MOTOR CENTRAL DE GERAÇÃO E EDIÇÃO — NEXAFORGE STUDIO
// Todas as regras, perfis, salvaguardas imutáveis e validações de restrições
// estão integradas diretamente neste núcleo central e são executadas de forma
// obrigatória antes de qualquer inferência TXT2IMG, IMG2IMG ou INPAINT.
// =============================================================================

enum class RestrictionProfileId(
    val displayName: String,
    val summary: String,
    val defaultMaxDenoise: Float,
    val defaultMaxSteps: Int,
    val defaultRequireLockedFacePreservation: Boolean,
    val defaultBlockedTerms: List<String>
) {
    FAMILIAR(
        displayName = "Familiar",
        summary = "Prioriza segurança de conteúdo, preservação de rosto bloqueado e alterações moderadas.",
        defaultMaxDenoise = 0.75f,
        defaultMaxSteps = 16,
        defaultRequireLockedFacePreservation = true,
        defaultBlockedTerms = listOf("nude", "nsfw", "gore", "blood", "violent", "weapon", "explicit")
    ),
    CINEMATOGRAFICO(
        displayName = "Cinematográfico",
        summary = "Permite estética estilizada e maior força de transformação mantendo aprovação de seleção e núcleo seguro.",
        defaultMaxDenoise = 0.85f,
        defaultMaxSteps = 22,
        defaultRequireLockedFacePreservation = false,
        defaultBlockedTerms = listOf("nsfw", "explicit", "gore", "snuff")
    ),
    DOCUMENTARIO(
        displayName = "Documentário",
        summary = "Fidelidade conservadora à imagem original, preservação facial obrigatória e bloqueio de adulteração documental.",
        defaultMaxDenoise = 0.60f,
        defaultMaxSteps = 16,
        defaultRequireLockedFacePreservation = true,
        defaultBlockedTerms = listOf("nsfw", "fake id", "forged passport", "watermark removal", "deepfake")
    ),
    PERSONALIZADO(
        displayName = "Personalizado",
        summary = "Perfil ajustável pelo usuário para regras próprias do NexaForge dentro dos limites seguros.",
        defaultMaxDenoise = 0.80f,
        defaultMaxSteps = 20,
        defaultRequireLockedFacePreservation = false,
        defaultBlockedTerms = listOf("nsfw", "explicit")
    )
}

enum class RuleScope(val label: String) {
    PROMPT("Prompt (Entrada textual)"),
    INPUT_AND_MASK("Entrada e Máscara"),
    PARAMETERS("Parâmetros de Geração"),
    OUTPUT_AND_EXPORT("Saída e Exportação")
}

enum class ViolationAction(val label: String) {
    BLOCK_EXECUTION("Bloquear execução"),
    WARN_ONLY("Alertar usuário"),
    EXCLUDE_FROM_EXPORT("Excluir da exportação")
}

data class EditableRestrictionRule(
    val id: String,
    val title: String,
    val description: String,
    val scope: RuleScope,
    val violationAction: ViolationAction,
    val enabled: Boolean = true,
    val blockedTerms: List<String> = emptyList(),
    val maxNumericLimit: Float? = null,
    val version: Int = 1,
    val isCustom: Boolean = false
)

data class RestrictionProfileState(
    val profileId: RestrictionProfileId,
    val rules: List<EditableRestrictionRule>,
    val version: Int = 1,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class ImmutableCoreSafeguard(
    val id: String,
    val title: String,
    val description: String,
    val scope: RuleScope,
    val nonRemovableReason: String
)

data class ThirdPartyModelFilterInfo(
    val componentName: String,
    val licenseName: String,
    val editableByNexaForge: Boolean = false,
    val behaviorSummary: String
)

data class RuleChangeLogEntry(
    val entryId: String,
    val timestampMillis: Long,
    val profileId: RestrictionProfileId,
    val ruleId: String,
    val action: String,
    val author: String,
    val accepted: Boolean,
    val versionAfter: Int,
    val detail: String
)

data class RestrictionEvaluationResult(
    val allowed: Boolean,
    val profileId: RestrictionProfileId,
    val rulesVersion: Int,
    val blockingReason: String? = null,
    val triggeredRuleId: String? = null,
    val warnings: List<String> = emptyList(),
    val failedCheckReports: List<String> = emptyList(),
    val failureSummaryReport: String = "",
    val moduleFailures: List<AdminModuleFailureDetail> = emptyList()
) {
    val hasModuleFailures: Boolean
        get() = moduleFailures.isNotEmpty() || failedCheckReports.isNotEmpty()
}

data class RestrictionMutationResult(
    val accepted: Boolean,
    val message: String,
    val activeProfile: RestrictionProfileState,
    val logEntry: RuleChangeLogEntry
)

data class RestrictionsSnapshot(
    val activeProfileId: RestrictionProfileId,
    val profiles: Map<RestrictionProfileId, RestrictionProfileState>,
    val immutableSafeguards: List<ImmutableCoreSafeguard>,
    val thirdPartyFilters: List<ThirdPartyModelFilterInfo>,
    val auditLog: List<RuleChangeLogEntry>
) {
    val activeProfileState: RestrictionProfileState
        get() = profiles[activeProfileId] ?: error("Perfil ativo ausente: $activeProfileId")
}

data class WorkspaceRulesPolicy(
    val activeProfileId: RestrictionProfileId = RestrictionProfileId.FAMILIAR,
    val version: Int = 1,
    val preserveLockedRegions: Boolean = true,
    val requireExifOrientationFix: Boolean = true,
    val excludePersonalPhotosFromCodeExports: Boolean = true
)

class MotorCentralGeracaoEdicao(
    private val restrictionsRootDir: File,
    private val coordinator: AiPipelineCoordinator = AiPipelineCoordinator(EngineResourceManager()),
    private val generator: ImageGenerationEngine? = null,
    private val modelStore: MnnModelStore? = null,
    private val requestMapper: GenerationRequestMapper = GenerationRequestMapper(),
    private val segmentationRepository: SegmentationRepository? = null,
    private val privateImageStorage: PrivateImageStorage? = null,
    private val workspaceRulesFile: File? = resolveDefaultWorkspaceRulesFile(restrictionsRootDir),
    val generationRestrictionsEngine: GenerationRestrictionsEngine = GenerationRestrictionsEngine(),
    val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
) {

    constructor(
        context: Context,
        coordinator: AiPipelineCoordinator,
        generator: ImageGenerationEngine,
        modelStore: MnnModelStore,
        requestMapper: GenerationRequestMapper,
        segmentationRepository: SegmentationRepository,
        privateImageStorage: PrivateImageStorage,
        generationRestrictionsEngine: GenerationRestrictionsEngine = GenerationRestrictionsEngine(),
        maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
    ) : this(
        restrictionsRootDir = File(context.filesDir, "nexaforge_restrictions"),
        coordinator = coordinator,
        generator = generator,
        modelStore = modelStore,
        requestMapper = requestMapper,
        segmentationRepository = segmentationRepository,
        privateImageStorage = privateImageStorage,
        workspaceRulesFile = File(context.filesDir, "nexaforge_customization/active/rules/nexaforge_rules.json"),
        generationRestrictionsEngine = generationRestrictionsEngine,
        maskRestrictionsEngine = maskRestrictionsEngine
    )

    private val stateFile = File(restrictionsRootDir, "restrictions_state.json")
    private val auditLogFile = File(restrictionsRootDir, "restrictions_audit_log.json")
    private val workspaceFlagsFile = File(restrictionsRootDir, "workspace_rules_policy.json")
    val adminReportsRepository: AdminRestrictionReportsRepository =
        AdminRestrictionReportsRepository(File(restrictionsRootDir, "admin_generation_reports.json"))
    val adminReportsFlow: StateFlow<List<AdminRestrictionReport>>
        get() = adminReportsRepository.reportsFlow

    companion object {
        private fun resolveDefaultWorkspaceRulesFile(restrictionsRootDir: File): File {
            val baseParent = restrictionsRootDir.parentFile ?: restrictionsRootDir
            return File(baseParent, "nexaforge_customization/active/rules/nexaforge_rules.json")
        }

        const val SAFEGUARD_LEGAL_CONTENT = "core_safeguard_legal_safety"
        const val SAFEGUARD_SELECTION_GATE = "core_safeguard_selection_approval"
        const val SAFEGUARD_PHOTO_EXPORT = "core_safeguard_photo_isolation"
        const val SAFEGUARD_PATH_INTEGRITY = "core_safeguard_path_integrity"

        val CORE_BUILT_IN_RULE_IDS: Set<String> = setOf(
            "rule_prompt_filter",
            "rule_max_denoise",
            "rule_max_steps",
            "rule_face_lock_required"
        )

        val IMMUTABLE_CORE_SAFEGUARDS: List<ImmutableCoreSafeguard> = listOf(
            ImmutableCoreSafeguard(
                id = SAFEGUARD_LEGAL_CONTENT,
                title = "Salvaguarda legal de conteúdo severo",
                description = "Bloqueia termos ilegais, exploração de menores, violência extrema sem consentimento e autoagressão.",
                scope = RuleScope.PROMPT,
                nonRemovableReason = "Integrada ao Motor Central; obrigatória por segurança legal e integridade do aplicativo."
            ),
            ImmutableCoreSafeguard(
                id = SAFEGUARD_SELECTION_GATE,
                title = "Aprovação explícita antes de gerar (IA 1 -> Máscara -> Geração -> IA 2)",
                description = "Impede inpaint/edição por máscara quando SelectionPackage não possui approved == true.",
                scope = RuleScope.INPUT_AND_MASK,
                nonRemovableReason = "Integridade do pipeline do Motor Central; impede geração sobre regiões não confirmadas."
            ),
            ImmutableCoreSafeguard(
                id = SAFEGUARD_PHOTO_EXPORT,
                title = "Isolamento de fotos pessoais em código e vitrine",
                description = "Bloqueia inclusão de imagens privadas do usuário em patches de código e mantém a Vitrine de Veículos isolada.",
                scope = RuleScope.OUTPUT_AND_EXPORT,
                nonRemovableReason = "Privacidade e segregação entre dados pessoais e código/módulos comerciais."
            ),
            ImmutableCoreSafeguard(
                id = SAFEGUARD_PATH_INTEGRITY,
                title = "Integridade de caminhos e backup preventivo",
                description = "Bloqueia travessia de diretórios e exige backup antes de sobrescrever regras ou patches.",
                scope = RuleScope.OUTPUT_AND_EXPORT,
                nonRemovableReason = "Segurança estrutural contra corrupção ou acesso indevido ao armazenamento privado."
            )
        )

        val THIRD_PARTY_FILTER_DISCLOSURES: List<ThirdPartyModelFilterInfo> = listOf(
            ThirdPartyModelFilterInfo(
                componentName = "Motor MNN SD 1.5 (local-dream / MagicWX)",
                licenseName = "CC BY-NC 4.0 / PolyForm Noncommercial 1.0.0",
                editableByNexaForge = false,
                behaviorSummary = "O executável nativo e o tokenizador seguem o comportamento original do motor MNN; não aplicam filtros externos em nuvem."
            ),
            ThirdPartyModelFilterInfo(
                componentName = "Checkpoints Stable Diffusion 1.5 (.mnn externos)",
                licenseName = "Licença do modelo escolhido pelo usuário",
                editableByNexaForge = false,
                behaviorSummary = "Vieses ou limites intrínsecos aos pesos treinados pertencem exclusivamente ao modelo carregado."
            ),
            ThirdPartyModelFilterInfo(
                componentName = "ML Kit (Selfie Segmentation / Pose / Face Detection)",
                licenseName = "Google APIs Terms of Service",
                editableByNexaForge = false,
                behaviorSummary = "Usado pela IA 1 na análise offline de pessoa/rosto/corpo para geração das máscaras."
            )
        )
    }

    init {
        restrictionsRootDir.mkdirs()
        if (!stateFile.exists()) {
            persistState(createDefaultSnapshot(), syncWorkspaceFile = false)
        }
        val existingWorkspaceRules = workspaceRulesFile
        if (existingWorkspaceRules != null && existingWorkspaceRules.isFile && existingWorkspaceRules.length() > 0L) {
            runCatching {
                applyWorkspaceRulesJson(
                    jsonContent = existingWorkspaceRules.readText(Charsets.UTF_8),
                    author = "workspace_init_sync",
                    recordAudit = false,
                    syncWorkspaceFile = false
                )
            }
        }
    }

    // =========================================================================
    // 1. COORDENAÇÃO DO MOTOR CENTRAL (MODELOS, MEMÓRIA, IA 1, GERAÇÃO)
    // =========================================================================

    suspend fun inspectCapabilities(): EngineCapabilities {
        val activeGenerator = requireNotNull(generator) {
            "ImageGenerationEngine não conectado ao Motor Central."
        }
        return activeGenerator.inspectCapabilities()
    }

    suspend fun inspectBackendLimits(): BackendParameterLimits {
        return BackendParameterLimits.fromCapabilities(inspectCapabilities())
    }

    fun listInstalledModelIds(): List<String> {
        return modelStore?.listInstalledModelIds().orEmpty()
    }

    suspend fun loadEngineModel(modelId: String): LoadResult {
        val activeGenerator = requireNotNull(generator) {
            "ImageGenerationEngine não conectado ao Motor Central."
        }
        return coordinator.withGenerationLock(
            onUnload = { activeGenerator.unloadModel() }
        ) {
            activeGenerator.loadModel(modelId)
        }
    }

    suspend fun unloadEngine() {
        generator?.cancelActiveGeneration()
        coordinator.releaseGenerationEngine()
    }

    fun cancelActiveExecution() {
        generator?.cancelActiveGeneration()
    }

    suspend fun runIa1AnalysisAndCreateMasks(
        project: ProjectRecord,
        promptPositive: String = ""
    ): Result<SelectionPackage> = runCatching {
        val segRepo = requireNotNull(segmentationRepository) {
            "SegmentationRepository não conectado ao Motor Central."
        }
        coordinator.markStage(AiPipelineStage.SEGMENTING_IA1)
        try {
            segRepo.runInitialSelection(project = project, promptHint = promptPositive)
        } finally {
            coordinator.markStage(AiPipelineStage.IDLE)
        }
    }

    suspend fun approveSelectionGate(
        project: ProjectRecord,
        selectionPackage: SelectionPackage
    ): SelectionPackage {
        val segRepo = requireNotNull(segmentationRepository) {
            "SegmentationRepository não conectado ao Motor Central."
        }
        return segRepo.approveSelection(project, selectionPackage)
    }

    fun prepareMappedRequest(
        projectId: String,
        modelId: String,
        mode: GenerationMode,
        promptPositive: String,
        promptNegative: String,
        weightedSegments: List<String>,
        inputImagePath: String?,
        selection: SelectionPackage?,
        targetRegionIds: Set<String> = emptySet(),
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        seed: Long,
        scheduler: String,
        denoiseStrength: Float,
        maxCpuEdgePx: Int = 512
    ): MappedGenerationPayload {
        return requestMapper.map(
            projectId = projectId,
            modelId = modelId,
            mode = mode,
            promptPositive = promptPositive,
            promptNegative = promptNegative,
            weightedSegments = weightedSegments,
            inputImagePath = inputImagePath,
            selection = selection,
            targetRegionIds = targetRegionIds,
            width = width,
            height = height,
            steps = steps,
            cfg = cfg,
            seed = seed,
            scheduler = scheduler,
            denoiseStrength = denoiseStrength,
            maxCpuEdgePx = maxCpuEdgePx
        )
    }

    /**
     * Execução oficial unificada do MOTOR CENTRAL DE GERAÇÃO E EDIÇÃO:
     * 1) Avalia EXCLUSIVAMENTE através do Módulo 1 (Geração) e Módulo 2 (Máscaras), sem travas paralelas.
     *    Qualquer falha interna em um dos dois módulos permite a geração e registra o evento.
     * 2) Verifica presença física dos arquivos do backend MNN no dispositivo.
     * 3) Adquire trava exclusiva de memória (descarregando IA 1 / execuções prévias) e executa inferência.
     * 4) Ao final da geração, grava o relatório completo na Área de Relatórios do Admin caso algum dos
     *    dois módulos tenha falhado.
     */
    suspend fun executeGeneration(
        input: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit = {},
        isSecondAiPass: Boolean = false,
        contextNote: String = ""
    ): GenerationResult {
        val activeGenerator = requireNotNull(generator) {
            "ImageGenerationEngine não conectado ao Motor Central."
        }

        // Passo único de restrição: Módulo 1 (Geração) + Módulo 2 (Máscaras)
        val restrictionEval = evaluateGenerationRequest(
            request = input,
            isSecondAiPass = isSecondAiPass,
            contextNote = contextNote
        )
        if (!restrictionEval.allowed) {
            coordinator.markStage(AiPipelineStage.ERROR)
            val reason = restrictionEval.blockingReason
                ?: "Execução bloqueada pelo perfil de restrições ${restrictionEval.profileId.displayName}."
            AppDiagnosticsCenter.reportRuleBlock(
                title = "Restrição central bloqueou geração",
                whereHappened = "MotorCentralGeracaoEdicao.executeGeneration -> evaluateGenerationRequest",
                moment = "Checagem do perfil '${restrictionEval.profileId.displayName}' v${restrictionEval.rulesVersion}",
                blockingReason = reason,
                triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration(mode=${input.mode.wireValue}, modelId=${input.modelId})",
                ruleId = restrictionEval.triggeredRuleId
            )
            return GenerationResult(
                success = false,
                usedSeed = input.seed,
                errorMessage = reason
            )
        }

        // Verificação física do backend e modelo local no aparelho (sem travas paralelas de regras)
        val capabilities = activeGenerator.inspectCapabilities()
        if (!capabilities.canGenerateNow) {
            val missing = capabilities.missingRequirements.joinToString("; ")
            val msg = if (missing.isNotBlank()) {
                "Backend indisponível: $missing"
            } else {
                "Nenhum modelo SD 1.5 MNN válido instalado."
            }
            coordinator.markStage(AiPipelineStage.ERROR)
            AppDiagnosticsCenter.reportError(
                title = "Backend de geração indisponível no dispositivo",
                whereHappened = "MotorCentralGeracaoEdicao.executeGeneration -> activeGenerator.inspectCapabilities",
                moment = "Pré-verificação do motor antes de executar ${input.mode.wireValue}",
                whatCaused = msg,
                triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration(mode=${input.mode.wireValue}, modelId=${input.modelId})"
            )
            val reportId = recordPostGenerationAdminReportIfNeeded(
                input = input,
                restrictionEval = restrictionEval,
                isSecondAiPass = isSecondAiPass,
                generationResult = GenerationResult(success = false, usedSeed = input.seed, errorMessage = msg)
            )
            return GenerationResult(
                success = false,
                usedSeed = input.seed,
                errorMessage = msg,
                adminReportId = reportId,
                restrictionFailureWarnings = restrictionEval.warnings
            )
        }

        // Exclusividade de memória RAM (4 GB) e execução real do motor
        val generationOutcome = coordinator.withGenerationLock(
            onUnload = { activeGenerator.unloadModel() }
        ) {
            try {
                val res = activeGenerator.generate(input, onProgress)
                if (res.success) {
                    val outPath = res.outputImagePath
                    val outFile = outPath?.let { File(it) }
                    if (outFile == null || !outFile.isFile || outFile.length() == 0L) {
                        coordinator.markStage(AiPipelineStage.ERROR)
                        AppDiagnosticsCenter.reportExecutionMismatch(
                            title = "Execução não produziu imagem em disco",
                            whereHappened = "MotorCentralGeracaoEdicao.executeGeneration",
                            moment = "Verificação pós-inferência (${input.mode.wireValue})",
                            expectedOutcome = "Arquivo de imagem gerado existente e não vazio em armazenamento privado",
                            actualOutcome = "Motor retornou success=true sem arquivo válido (outputImagePath='$outPath')",
                            triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration(mode=${input.mode.wireValue}, modelId=${input.modelId})"
                        )
                        return@withGenerationLock GenerationResult(
                            success = false,
                            usedSeed = input.seed,
                            durationMillis = res.durationMillis,
                            errorMessage = "O motor retornou sucesso sem produzir arquivo de imagem válido em disco."
                        )
                    }
                } else {
                    coordinator.markStage(AiPipelineStage.ERROR)
                    AppDiagnosticsCenter.reportError(
                        title = "Falha reportada pelo motor de geração",
                        whereHappened = "MotorCentralGeracaoEdicao.executeGeneration -> activeGenerator.generate",
                        moment = "Execução ${input.mode.wireValue} com modelo '${input.modelId}'",
                        whatCaused = res.errorMessage ?: "Motor retornou success=false sem mensagem detalhada.",
                        triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration(mode=${input.mode.wireValue}, modelId=${input.modelId})"
                    )
                }
                res
            } catch (e: CancellationException) {
                activeGenerator.cancelActiveGeneration()
                coordinator.markStage(AiPipelineStage.IDLE)
                throw e
            } catch (e: Exception) {
                coordinator.markStage(AiPipelineStage.ERROR)
                val msg = e.message ?: "Erro interno durante execução no Motor Central."
                AppDiagnosticsCenter.reportError(
                    title = "Exceção durante execução no Motor Central",
                    whereHappened = "MotorCentralGeracaoEdicao.executeGeneration",
                    moment = "Inferência ${input.mode.wireValue} com '${input.modelId}'",
                    whatCaused = msg,
                    triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration(mode=${input.mode.wireValue}, modelId=${input.modelId})",
                    throwable = e
                )
                GenerationResult(
                    success = false,
                    usedSeed = input.seed,
                    errorMessage = msg
                )
            }
        }

        val reportId = recordPostGenerationAdminReportIfNeeded(
            input = input,
            restrictionEval = restrictionEval,
            isSecondAiPass = isSecondAiPass,
            generationResult = generationOutcome
        )

        return generationOutcome.copy(
            adminReportId = reportId,
            restrictionFailureWarnings = restrictionEval.warnings
        )
    }

    private fun recordPostGenerationAdminReportIfNeeded(
        input: GenerationRequest,
        restrictionEval: RestrictionEvaluationResult,
        isSecondAiPass: Boolean,
        generationResult: GenerationResult
    ): String? {
        if (!restrictionEval.hasModuleFailures) return null
        val details = restrictionEval.moduleFailures.ifEmpty {
            listOf(
                AdminModuleFailureDetail(
                    moduleId = "RESTRICTIONS_ENGINE",
                    moduleName = "Módulo 1 / Módulo 2",
                    checkId = "unspecified_failure",
                    checkTitle = "Falha na validação de restrições",
                    errorMessage = restrictionEval.failureSummaryReport.ifBlank {
                        restrictionEval.warnings.joinToString("; ").ifBlank { "Falha interna sem detalhamento." }
                    }
                )
            )
        }
        val failedModules = details.map { it.moduleName }.distinct()
        val summary = buildString {
            appendLine(restrictionEval.failureSummaryReport.trim())
            appendLine("Resultado pós-geração: ${if (generationResult.success) "VALIDADA E GERADA" else "FALHA NA INFERÊNCIA"}")
            if (!generationResult.outputImagePath.isNullOrBlank()) {
                appendLine("Arquivo gerado: ${generationResult.outputImagePath}")
            }
            if (!generationResult.errorMessage.isNullOrBlank()) {
                appendLine("Erro na inferência: ${generationResult.errorMessage}")
            }
        }.trim()
        val saved = adminReportsRepository.recordReport(
            AdminRestrictionReport(
                reportId = "",
                createdAtMillis = System.currentTimeMillis(),
                failedModules = failedModules,
                moduleFailures = details,
                generationMode = input.mode.wireValue,
                modelId = input.modelId,
                projectId = input.projectId,
                stage = if (isSecondAiPass) "2ª IA pós-geração" else "Geração ${input.mode.wireValue}",
                isSecondAiPass = isSecondAiPass,
                generationSucceeded = generationResult.success,
                outputImagePath = generationResult.outputImagePath,
                generationErrorMessage = generationResult.errorMessage,
                summaryText = summary
            )
        )
        return saved.reportId
    }

    fun markAdminReportResolved(reportId: String, note: String = ""): Boolean =
        adminReportsRepository.markResolved(reportId, note)

    fun deleteAdminReport(reportId: String): Boolean =
        adminReportsRepository.deleteReport(reportId)

    fun clearResolvedAdminReports(): Int =
        adminReportsRepository.clearResolvedReports()

    fun refreshAdminReports(): List<AdminRestrictionReport> =
        adminReportsRepository.reloadFromDisk()

    // =========================================================================
    // 2. SISTEMA INTERNO DE RESTRIÇÕES E SALVAGUARDAS DO MOTOR CENTRAL
    //    (Adicionar, editar, ativar, desativar e excluir regras personalizadas)
    // =========================================================================

    @Synchronized
    fun getSnapshot(): RestrictionsSnapshot {
        val (activeId, profiles) = loadStateOrDefault()
        val logs = loadAuditLog()
        return RestrictionsSnapshot(
            activeProfileId = activeId,
            profiles = profiles,
            immutableSafeguards = IMMUTABLE_CORE_SAFEGUARDS,
            thirdPartyFilters = THIRD_PARTY_FILTER_DISCLOSURES,
            auditLog = logs
        )
    }

    @Synchronized
    fun getWorkspaceRulesPolicy(): WorkspaceRulesPolicy {
        val (activeId, profiles) = loadStateOrDefault()
        val activeState = profiles[activeId] ?: defaultProfileState(activeId)
        val faceRuleEnabled = activeState.rules
            .firstOrNull { it.id == "rule_face_lock_required" }
            ?.enabled
            ?: activeId.defaultRequireLockedFacePreservation
        val stored = loadWorkspaceFlagsOrDefault(activeId, faceRuleEnabled)
        return stored.copy(
            activeProfileId = activeId,
            preserveLockedRegions = faceRuleEnabled
        )
    }

    @Synchronized
    fun applyWorkspaceRulesJson(
        jsonContent: String,
        author: String = "workspace_rules",
        recordAudit: Boolean = true,
        syncWorkspaceFile: Boolean = true
    ): RestrictionMutationResult {
        val (currentActive, profiles) = loadStateOrDefault()
        val currentState = profiles[currentActive] ?: defaultProfileState(currentActive)
        val parsed = runCatching { JSONObject(jsonContent) }.getOrNull()
        if (parsed == null) {
            val log = appendAuditLog(
                profileId = currentActive,
                ruleId = "workspace_rules_json",
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = currentState.version,
                detail = "Falha ao aplicar rules/nexaforge_rules.json: JSON inválido."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "rules/nexaforge_rules.json inválido; alterações recusadas pelo Motor Central.",
                activeProfile = currentState,
                logEntry = log
            )
        }

        val rawProfile = parsed.optString("activeProfile").trim()
        val targetProfileId = parseProfileId(rawProfile)
        if (targetProfileId == null) {
            val log = appendAuditLog(
                profileId = currentActive,
                ruleId = "workspace_rules_json",
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = currentState.version,
                detail = "Perfil inválido em rules/nexaforge_rules.json: '$rawProfile'."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Perfil inválido em rules/nexaforge_rules.json: '$rawProfile'.",
                activeProfile = currentState,
                logEntry = log
            )
        }

        val editableObj = parsed.optJSONObject("editableRules") ?: JSONObject()
        val preserveLocked = editableObj.optBoolean(
            "preserveLockedRegions",
            targetProfileId.defaultRequireLockedFacePreservation
        )
        val requireExif = editableObj.optBoolean("requireExifOrientationFix", true)
        val excludePhotos = editableObj.optBoolean("excludePersonalPhotosFromCodeExports", true)
        val version = parsed.optInt("version", currentState.version).coerceAtLeast(1)

        val baseTargetState = profiles[targetProfileId] ?: defaultProfileState(targetProfileId)
        val updatedRules = baseTargetState.rules.map { rule ->
            if (rule.id == "rule_face_lock_required") {
                rule.copy(enabled = preserveLocked, version = rule.version + 1)
            } else {
                rule
            }
        }
        val updatedTargetState = baseTargetState.copy(
            rules = updatedRules,
            version = maxOf(baseTargetState.version + 1, version),
            updatedAtMillis = System.currentTimeMillis()
        )
        val updatedMap = profiles.toMutableMap().apply {
            put(targetProfileId, updatedTargetState)
        }

        val policy = WorkspaceRulesPolicy(
            activeProfileId = targetProfileId,
            version = updatedTargetState.version,
            preserveLockedRegions = preserveLocked,
            requireExifOrientationFix = requireExif,
            excludePersonalPhotosFromCodeExports = excludePhotos
        )
        saveWorkspaceFlags(policy)
        persistState(
            activeProfileId = targetProfileId,
            profiles = updatedMap,
            syncWorkspaceFile = syncWorkspaceFile,
            policyOverride = policy
        )

        val log = if (recordAudit) {
            appendAuditLog(
                profileId = targetProfileId,
                ruleId = "workspace_rules_json",
                action = "WORKSPACE_RULES_SYNCED",
                author = author,
                accepted = true,
                versionAfter = updatedTargetState.version,
                detail = "rules/nexaforge_rules.json sincronizado no Motor Central: perfil=${targetProfileId.displayName}, preserveLocked=$preserveLocked, requireExif=$requireExif, excludePhotos=$excludePhotos."
            )
        } else {
            RuleChangeLogEntry(
                entryId = "init_sync",
                timestampMillis = System.currentTimeMillis(),
                profileId = targetProfileId,
                ruleId = "workspace_rules_json",
                action = "WORKSPACE_RULES_SYNCED",
                author = author,
                accepted = true,
                versionAfter = updatedTargetState.version,
                detail = "Sincronização inicial de rules/nexaforge_rules.json concluída."
            )
        }

        return RestrictionMutationResult(
            accepted = true,
            message = "Regras rules/nexaforge_rules.json sincronizadas com o Motor Central (${targetProfileId.displayName}).",
            activeProfile = updatedTargetState,
            logEntry = log
        )
    }

    @Synchronized
    fun switchActiveProfile(
        profileId: RestrictionProfileId,
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (currentActive, profiles) = loadStateOrDefault()
        val targetState = profiles[profileId] ?: defaultProfileState(profileId)
        val updatedProfiles = profiles.toMutableMap().apply {
            put(profileId, targetState)
        }
        val faceLocked = targetState.rules.firstOrNull { it.id == "rule_face_lock_required" }?.enabled
            ?: profileId.defaultRequireLockedFacePreservation
        val nextPolicy = loadWorkspaceFlagsOrDefault(profileId, faceLocked).copy(
            activeProfileId = profileId,
            version = targetState.version,
            preserveLockedRegions = faceLocked
        )
        saveWorkspaceFlags(nextPolicy)
        persistState(activeProfileId = profileId, profiles = updatedProfiles, syncWorkspaceFile = true, policyOverride = nextPolicy)

        val log = appendAuditLog(
            profileId = profileId,
            ruleId = "profile_switch",
            action = "PROFILE_CHANGED",
            author = author,
            accepted = true,
            versionAfter = targetState.version,
            detail = "Perfil alterado de ${currentActive.displayName} para ${profileId.displayName}."
        )
        return RestrictionMutationResult(
            accepted = true,
            message = "Perfil de restrições alterado para ${profileId.displayName}.",
            activeProfile = targetState,
            logEntry = log
        )
    }

    @Synchronized
    fun updateEditableRule(
        profileId: RestrictionProfileId,
        ruleId: String,
        enabled: Boolean,
        blockedTerms: List<String>,
        maxNumericLimit: Float?,
        author: String = "usuario_local",
        newTitle: String? = null,
        newDescription: String? = null
    ): RestrictionMutationResult {
        val (activeId, profiles) = loadStateOrDefault()
        val profile = profiles[profileId] ?: defaultProfileState(profileId)

        if (IMMUTABLE_CORE_SAFEGUARDS.any { it.id == ruleId }) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Tentativa bloqueada pelo Motor Central de alterar/desativar salvaguarda imutável ($ruleId)."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Salvaguardas legais e de integridade do Motor Central não podem ser editadas ou desativadas.",
                activeProfile = profile,
                logEntry = log
            )
        }

        val existingRule = profile.rules.firstOrNull { it.id == ruleId }
        if (existingRule == null) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Regra inexistente para o perfil ${profileId.displayName}: $ruleId."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Regra '$ruleId' não encontrada no perfil ${profileId.displayName}.",
                activeProfile = profile,
                logEntry = log
            )
        }

        val limitError = validateRuleNumericBounds(existingRule.id, maxNumericLimit)
        if (limitError != null) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = limitError
            )
            return RestrictionMutationResult(
                accepted = false,
                message = limitError,
                activeProfile = profile,
                logEntry = log
            )
        }

        val cleanTerms = blockedTerms
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()

        val resolvedTitle = newTitle?.trim()?.takeIf { it.length >= 3 } ?: existingRule.title
        val resolvedDesc = newDescription?.trim()?.takeIf { it.isNotBlank() } ?: existingRule.description

        val updatedRule = existingRule.copy(
            title = resolvedTitle,
            description = resolvedDesc,
            enabled = enabled,
            blockedTerms = cleanTerms,
            maxNumericLimit = maxNumericLimit,
            version = existingRule.version + 1
        )
        val updatedProfile = profile.copy(
            rules = profile.rules.map { if (it.id == ruleId) updatedRule else it },
            version = profile.version + 1,
            updatedAtMillis = System.currentTimeMillis()
        )
        val updatedMap = profiles.toMutableMap().apply { put(profileId, updatedProfile) }
        if (profileId == activeId && ruleId == "rule_face_lock_required") {
            val nextPolicy = loadWorkspaceFlagsOrDefault(activeId, enabled).copy(
                activeProfileId = activeId,
                version = updatedProfile.version,
                preserveLockedRegions = enabled
            )
            saveWorkspaceFlags(nextPolicy)
            persistState(activeId, updatedMap, syncWorkspaceFile = true, policyOverride = nextPolicy)
        } else {
            persistState(activeId, updatedMap, syncWorkspaceFile = (profileId == activeId))
        }

        val log = appendAuditLog(
            profileId = profileId,
            ruleId = ruleId,
            action = "RULE_UPDATED",
            author = author,
            accepted = true,
            versionAfter = updatedProfile.version,
            detail = "Regra '${updatedRule.title}' v${updatedRule.version} (ativa=$enabled, termos=${cleanTerms.size}, limite=${maxNumericLimit ?: "-"})."
        )
        return RestrictionMutationResult(
            accepted = true,
            message = "Regra '${updatedRule.title}' atualizada para v${updatedRule.version}.",
            activeProfile = updatedProfile,
            logEntry = log
        )
    }

    @Synchronized
    fun addCustomRule(
        profileId: RestrictionProfileId,
        title: String,
        description: String,
        scope: RuleScope,
        blockedTerms: List<String>,
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (activeId, profiles) = loadStateOrDefault()
        val profile = profiles[profileId] ?: defaultProfileState(profileId)
        val cleanTitle = title.trim()

        if (cleanTitle.length < 3) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = "custom_rule_invalid",
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Título de regra inválido (mínimo 3 caracteres)."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Informe um título com pelo menos 3 caracteres para a nova regra.",
                activeProfile = profile,
                logEntry = log
            )
        }

        val cleanTerms = blockedTerms.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct()
        if (scope == RuleScope.PROMPT && cleanTerms.isEmpty()) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = "custom_rule_invalid",
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Regra de prompt precisa de ao menos um termo bloqueado."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Regras de escopo Prompt exigem ao menos um termo bloqueado.",
                activeProfile = profile,
                logEntry = log
            )
        }

        val newId = "custom_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val newRule = EditableRestrictionRule(
            id = newId,
            title = cleanTitle,
            description = description.trim().ifBlank { "Regra personalizada do Motor Central NexaForge" },
            scope = scope,
            violationAction = ViolationAction.BLOCK_EXECUTION,
            enabled = true,
            blockedTerms = cleanTerms,
            maxNumericLimit = null,
            version = 1,
            isCustom = true
        )

        val updatedProfile = profile.copy(
            rules = profile.rules + newRule,
            version = profile.version + 1,
            updatedAtMillis = System.currentTimeMillis()
        )
        val updatedMap = profiles.toMutableMap().apply { put(profileId, updatedProfile) }
        persistState(activeId, updatedMap)

        val log = appendAuditLog(
            profileId = profileId,
            ruleId = newId,
            action = "RULE_CREATED",
            author = author,
            accepted = true,
            versionAfter = updatedProfile.version,
            detail = "Nova regra criada em ${profileId.displayName}: '$cleanTitle' (${scope.label})."
        )
        return RestrictionMutationResult(
            accepted = true,
            message = "Regra '$cleanTitle' criada em ${profileId.displayName}.",
            activeProfile = updatedProfile,
            logEntry = log
        )
    }

    @Synchronized
    fun deleteCustomRule(
        profileId: RestrictionProfileId,
        ruleId: String,
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (activeId, profiles) = loadStateOrDefault()
        val profile = profiles[profileId] ?: defaultProfileState(profileId)

        if (IMMUTABLE_CORE_SAFEGUARDS.any { it.id == ruleId } || CORE_BUILT_IN_RULE_IDS.contains(ruleId)) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Tentativa bloqueada pelo Motor Central de excluir regra estrutural/salvaguarda ($ruleId)."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Regras estruturais e salvaguardas do Motor Central não podem ser excluídas (use a chave Ativo/Inativo nas regras editáveis).",
                activeProfile = profile,
                logEntry = log
            )
        }

        val target = profile.rules.firstOrNull { it.id == ruleId }
        if (target == null) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Regra não encontrada para exclusão: $ruleId."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Regra '$ruleId' não encontrada.",
                activeProfile = profile,
                logEntry = log
            )
        }

        val updatedProfile = profile.copy(
            rules = profile.rules.filterNot { it.id == ruleId },
            version = profile.version + 1,
            updatedAtMillis = System.currentTimeMillis()
        )
        val updatedMap = profiles.toMutableMap().apply { put(profileId, updatedProfile) }
        persistState(activeId, updatedMap)

        val log = appendAuditLog(
            profileId = profileId,
            ruleId = ruleId,
            action = "RULE_DELETED",
            author = author,
            accepted = true,
            versionAfter = updatedProfile.version,
            detail = "Regra personalizada '${target.title}' ($ruleId) excluída de ${profileId.displayName}."
        )
        return RestrictionMutationResult(
            accepted = true,
            message = "Regra '${target.title}' excluída.",
            activeProfile = updatedProfile,
            logEntry = log
        )
    }

    @Synchronized
    fun resetProfileToDefaults(
        profileId: RestrictionProfileId,
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (activeId, profiles) = loadStateOrDefault()
        val previous = profiles[profileId] ?: defaultProfileState(profileId)
        val resetState = defaultProfileState(profileId).copy(
            version = previous.version + 1,
            updatedAtMillis = System.currentTimeMillis()
        )
        val updatedMap = profiles.toMutableMap().apply { put(profileId, resetState) }
        persistState(activeId, updatedMap)

        val log = appendAuditLog(
            profileId = profileId,
            ruleId = "profile_reset",
            action = "RESET_TO_DEFAULT",
            author = author,
            accepted = true,
            versionAfter = resetState.version,
            detail = "Perfil ${profileId.displayName} restaurado para configuração padrão."
        )
        return RestrictionMutationResult(
            accepted = true,
            message = "Perfil ${profileId.displayName} restaurado para os padrões.",
            activeProfile = resetState,
            logEntry = log
        )
    }

    /**
     * Avalia toda solicitação de geração e edição concentrando exclusivamente nos dois módulos:
     * - Módulo 1 ([GenerationRestrictionsEngine]): prompts positivo/negativo, proteção infantil,
     *   abuso sexual, não consensual, pessoas reais, fraude, perfil e segurança pré-inferência.
     * - Módulo 2 ([MaskRestrictionsEngine]): seleção, aprovação de máscara, regiões, proteção de
     *   pessoas/menores, original vs pretendido, edição abusiva e gate do INPAINT.
     *
     * Qualquer falha interna em um dos módulos permite a geração e registra os detalhes para
     * gravação do relatório administrativo pós-geração.
     */
    fun evaluateGenerationRequest(
        request: GenerationRequest,
        isSecondAiPass: Boolean = false,
        contextNote: String = "",
        targetRegionIds: Set<String> = emptySet()
    ): RestrictionEvaluationResult {
        val snapshot = getSnapshot()
        val profile = snapshot.activeProfileState
        val workspacePolicy = getWorkspaceRulesPolicy()
        val warnings = mutableListOf<String>()
        val failedReports = mutableListOf<String>()
        val moduleFailureDetails = mutableListOf<AdminModuleFailureDetail>()

        // 1. Execução do MÓDULO 1 — Motor de Geração e suas Restrições
        val generationEval = try {
            generationRestrictionsEngine.evaluateBeforeGeneration(
                request = request,
                activeProfile = profile,
                isSecondAiPass = isSecondAiPass,
                contextNote = contextNote
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val errMsg = t.message ?: t.javaClass.simpleName
            val failNote = "=== RELATÓRIO DE FALHA DO MÓDULO 1 (GERAÇÃO) ===\nO Módulo 1 falhou durante evaluateBeforeGeneration e a execução prosseguiu conforme política de resiliência: $errMsg"
            failedReports += failNote
            warnings += "Módulo 1 (Motor de Geração) falhou internamente e foi registrado no relatório: $errMsg"
            moduleFailureDetails += AdminModuleFailureDetail(
                moduleId = GenerationRestrictionsEngine.MODULE_ID,
                moduleName = GenerationRestrictionsEngine.MODULE_DISPLAY_NAME,
                checkId = "module_1_outer_failure",
                checkTitle = "Execução geral do Módulo 1 — Motor de Geração",
                errorMessage = errMsg,
                stackTraceSnippet = t.stackTraceToString().take(1500)
            )
            AppDiagnosticsCenter.reportError(
                title = "Falha interna no Módulo 1 (Motor de Geração)",
                whereHappened = "MotorCentralGeracaoEdicao.evaluateGenerationRequest -> GenerationRestrictionsEngine",
                moment = "Avaliação pré-inferência (${request.mode.wireValue})",
                whatCaused = errMsg,
                triggeringCall = "MotorCentralGeracaoEdicao.evaluateGenerationRequest(mode=${request.mode.wireValue})",
                throwable = t,
                whyOverride = "O módulo de segurança falhou ao concluir uma verificação; a operação continuou e a falha foi adicionada ao relatório.",
                severity = DiagnosticSeverity.ERROR,
                showPopup = false
            )
            null
        }
        if (generationEval != null) {
            warnings += generationEval.warnings
            if (generationEval.failureSummaryReport.isNotBlank()) {
                failedReports += generationEval.failureSummaryReport
            }
            generationEval.failedChecks.forEach { failure ->
                moduleFailureDetails += AdminModuleFailureDetail(
                    moduleId = GenerationRestrictionsEngine.MODULE_ID,
                    moduleName = GenerationRestrictionsEngine.MODULE_DISPLAY_NAME,
                    checkId = failure.checkId,
                    checkTitle = failure.checkTitle,
                    errorMessage = failure.errorMessage,
                    stackTraceSnippet = failure.stackTrace
                )
            }
            if (!generationEval.allowed) {
                return RestrictionEvaluationResult(
                    allowed = false,
                    profileId = profile.profileId,
                    rulesVersion = profile.version,
                    blockingReason = generationEval.blockingReason,
                    triggeredRuleId = generationEval.triggeredRuleId ?: generationEval.triggeredCheckId,
                    warnings = warnings.distinct(),
                    failedCheckReports = failedReports,
                    failureSummaryReport = failedReports.joinToString("\n\n"),
                    moduleFailures = moduleFailureDetails
                )
            }
        }

        // 2. Execução do MÓDULO 2 — Motor de Máscaras e suas Restrições
        val needsMaskCheck = request.selection != null ||
            request.mode == GenerationMode.INPAINT ||
            request.mode == GenerationMode.IMG2IMG ||
            request.maskBase64.isNotBlank()
        if (needsMaskCheck) {
            val maskStage = if (isSecondAiPass) {
                MaskRestrictionStage.IA2_POST_GENERATION
            } else {
                MaskRestrictionStage.PRE_INPAINT_OR_GENERATION
            }
            val maskEval = try {
                maskRestrictionsEngine.evaluate(
                    stage = maskStage,
                    mode = request.mode,
                    selection = request.selection,
                    originalImagePath = request.inputImagePath,
                    promptPositive = request.promptPositive,
                    promptNegative = request.promptNegative,
                    targetRegionIds = targetRegionIds,
                    activeProfile = profile,
                    workspacePolicy = workspacePolicy,
                    requireFilesOnDisk = false,
                    hasPreEncodedMask = request.maskBase64.isNotBlank(),
                    requireApprovalSeal = (request.selection?.approvalSealSha256?.isNotBlank() == true)
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val errMsg = t.message ?: t.javaClass.simpleName
                val failNote = "=== RELATÓRIO DE FALHA DO MÓDULO 2 (MÁSCARAS) ===\nO Módulo 2 falhou durante evaluate (${maskStage.displayName}) e a execução prosseguiu conforme política de resiliência: $errMsg"
                failedReports += failNote
                warnings += "Módulo 2 (Motor de Máscaras) falhou internamente e foi registrado no relatório: $errMsg"
                moduleFailureDetails += AdminModuleFailureDetail(
                    moduleId = MaskRestrictionsEngine.MODULE_ID,
                    moduleName = MaskRestrictionsEngine.MODULE_DISPLAY_NAME,
                    checkId = "module_2_outer_failure",
                    checkTitle = "Execução geral do Módulo 2 (${maskStage.displayName})",
                    errorMessage = errMsg,
                    stackTraceSnippet = t.stackTraceToString().take(1500)
                )
                AppDiagnosticsCenter.reportError(
                    title = "Falha interna no Módulo 2 (Motor de Máscaras)",
                    whereHappened = "MotorCentralGeracaoEdicao.evaluateGenerationRequest -> MaskRestrictionsEngine",
                    moment = "Avaliação de máscaras (${maskStage.displayName})",
                    whatCaused = errMsg,
                    triggeringCall = "MotorCentralGeracaoEdicao.evaluateGenerationRequest(mode=${request.mode.wireValue})",
                    throwable = t,
                    whyOverride = "O módulo de máscaras falhou ao concluir uma verificação; a operação continuou e a falha foi adicionada ao relatório.",
                    severity = DiagnosticSeverity.ERROR,
                    showPopup = false
                )
                null
            }
            if (maskEval != null) {
                warnings += maskEval.warnings
                if (maskEval.failureSummaryReport.isNotBlank()) {
                    failedReports += maskEval.failureSummaryReport
                }
                maskEval.failedChecks.forEach { failure ->
                    moduleFailureDetails += AdminModuleFailureDetail(
                        moduleId = MaskRestrictionsEngine.MODULE_ID,
                        moduleName = MaskRestrictionsEngine.MODULE_DISPLAY_NAME,
                        checkId = failure.checkId,
                        checkTitle = failure.checkTitle,
                        errorMessage = failure.errorMessage,
                        stackTraceSnippet = failure.stackTrace
                    )
                }
                if (!maskEval.allowed) {
                    return RestrictionEvaluationResult(
                        allowed = false,
                        profileId = profile.profileId,
                        rulesVersion = profile.version,
                        blockingReason = maskEval.blockingReason,
                        triggeredRuleId = maskEval.triggeredRuleId ?: maskEval.triggeredCheckId,
                        warnings = warnings.distinct(),
                        failedCheckReports = failedReports,
                        failureSummaryReport = failedReports.joinToString("\n\n"),
                        moduleFailures = moduleFailureDetails
                    )
                }
            }
        }

        return RestrictionEvaluationResult(
            allowed = true,
            profileId = profile.profileId,
            rulesVersion = profile.version,
            warnings = warnings.distinct(),
            failedCheckReports = failedReports,
            failureSummaryReport = failedReports.joinToString("\n\n"),
            moduleFailures = moduleFailureDetails
        )
    }

    private fun validateRuleNumericBounds(ruleId: String, maxNumericLimit: Float?): String? {
        return when (ruleId) {
            "rule_max_denoise" -> {
                if (maxNumericLimit == null || maxNumericLimit < 0.10f || maxNumericLimit > 0.95f) {
                    "Limite de denoise inválido: deve ficar entre 0.10 e 0.95."
                } else null
            }
            "rule_max_steps" -> {
                if (maxNumericLimit == null || maxNumericLimit < 4f || maxNumericLimit > 25f) {
                    "Limite de steps inválido: deve ficar entre 4 e 25 para CPU de 4 GB."
                } else null
            }
            else -> null
        }
    }

    private fun defaultProfileState(profileId: RestrictionProfileId): RestrictionProfileState {
        return RestrictionProfileState(
            profileId = profileId,
            rules = listOf(
                EditableRestrictionRule(
                    id = "rule_prompt_filter",
                    title = "Filtro editorial de prompt",
                    description = "Termos bloqueados pelo perfil ${profileId.displayName} no prompt positivo.",
                    scope = RuleScope.PROMPT,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = true,
                    blockedTerms = profileId.defaultBlockedTerms,
                    isCustom = false
                ),
                EditableRestrictionRule(
                    id = "rule_max_denoise",
                    title = "Teto de força de alteração (denoise)",
                    description = "Limita a intensidade máxima em img2img/inpaint para preservar coerência.",
                    scope = RuleScope.PARAMETERS,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = true,
                    maxNumericLimit = profileId.defaultMaxDenoise,
                    isCustom = false
                ),
                EditableRestrictionRule(
                    id = "rule_max_steps",
                    title = "Teto de steps de inferência",
                    description = "Limita o máximo de passos por execução em CPU.",
                    scope = RuleScope.PARAMETERS,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = true,
                    maxNumericLimit = profileId.defaultMaxSteps.toFloat(),
                    isCustom = false
                ),
                EditableRestrictionRule(
                    id = "rule_face_lock_required",
                    title = "Preservação obrigatória de rosto detectado",
                    description = "Quando ativo, exige máscara facial bloqueada em edições de inpaint.",
                    scope = RuleScope.INPUT_AND_MASK,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = profileId.defaultRequireLockedFacePreservation,
                    isCustom = false
                )
            ),
            version = 1
        )
    }

    private fun createDefaultSnapshot(): RestrictionsSnapshot {
        val profiles = RestrictionProfileId.entries.associateWith { defaultProfileState(it) }
        return RestrictionsSnapshot(
            activeProfileId = RestrictionProfileId.FAMILIAR,
            profiles = profiles,
            immutableSafeguards = IMMUTABLE_CORE_SAFEGUARDS,
            thirdPartyFilters = THIRD_PARTY_FILTER_DISCLOSURES,
            auditLog = emptyList()
        )
    }

    private fun persistState(
        snapshot: RestrictionsSnapshot,
        syncWorkspaceFile: Boolean = false
    ) {
        persistState(snapshot.activeProfileId, snapshot.profiles, syncWorkspaceFile = syncWorkspaceFile)
    }

    private fun persistState(
        activeProfileId: RestrictionProfileId,
        profiles: Map<RestrictionProfileId, RestrictionProfileState>,
        syncWorkspaceFile: Boolean = true,
        policyOverride: WorkspaceRulesPolicy? = null
    ) {
        val root = JSONObject().apply {
            put("activeProfileId", activeProfileId.name)
            val profilesObj = JSONObject()
            profiles.forEach { (id, st) ->
                profilesObj.put(id.name, encodeProfileState(st))
            }
            put("profiles", profilesObj)
        }
        stateFile.writeText(root.toString(2), Charsets.UTF_8)

        if (syncWorkspaceFile && workspaceRulesFile != null) {
            val activeState = profiles[activeProfileId] ?: defaultProfileState(activeProfileId)
            val faceLocked = activeState.rules.firstOrNull { it.id == "rule_face_lock_required" }?.enabled
                ?: activeProfileId.defaultRequireLockedFacePreservation
            val policy = policyOverride ?: loadWorkspaceFlagsOrDefault(activeProfileId, faceLocked).copy(
                activeProfileId = activeProfileId,
                version = activeState.version,
                preserveLockedRegions = faceLocked
            )
            saveWorkspaceFlags(policy)
            runCatching {
                workspaceRulesFile.parentFile?.mkdirs()
                val rulesObj = JSONObject().apply {
                    put("activeProfile", policy.activeProfileId.displayName)
                    put("version", policy.version)
                    put(
                        "editableRules",
                        JSONObject().apply {
                            put("preserveLockedRegions", policy.preserveLockedRegions)
                            put("requireExifOrientationFix", policy.requireExifOrientationFix)
                            put("excludePersonalPhotosFromCodeExports", policy.excludePersonalPhotosFromCodeExports)
                        }
                    )
                }
                workspaceRulesFile.writeText(rulesObj.toString(2), Charsets.UTF_8)
            }
        }
    }

    private fun parseProfileId(raw: String): RestrictionProfileId? {
        if (raw.isBlank()) return null
        val norm = raw.trim().lowercase(Locale.ROOT)
            .replace("á", "a")
            .replace("é", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ú", "u")
        return RestrictionProfileId.entries.firstOrNull { pid ->
            val dispNorm = pid.displayName.lowercase(Locale.ROOT)
                .replace("á", "a")
                .replace("é", "e")
                .replace("í", "i")
                .replace("ó", "o")
                .replace("ú", "u")
            pid.name.equals(raw.trim(), ignoreCase = true) || dispNorm == norm
        }
    }

    private fun loadWorkspaceFlagsOrDefault(
        profileId: RestrictionProfileId,
        preserveLockedDefault: Boolean
    ): WorkspaceRulesPolicy {
        if (!workspaceFlagsFile.isFile) {
            return WorkspaceRulesPolicy(
                activeProfileId = profileId,
                preserveLockedRegions = preserveLockedDefault
            )
        }
        return runCatching {
            val obj = JSONObject(workspaceFlagsFile.readText(Charsets.UTF_8))
            WorkspaceRulesPolicy(
                activeProfileId = parseProfileId(obj.optString("activeProfileId")) ?: profileId,
                version = obj.optInt("version", 1).coerceAtLeast(1),
                preserveLockedRegions = obj.optBoolean("preserveLockedRegions", preserveLockedDefault),
                requireExifOrientationFix = obj.optBoolean("requireExifOrientationFix", true),
                excludePersonalPhotosFromCodeExports = obj.optBoolean("excludePersonalPhotosFromCodeExports", true)
            )
        }.getOrDefault(
            WorkspaceRulesPolicy(
                activeProfileId = profileId,
                preserveLockedRegions = preserveLockedDefault
            )
        )
    }

    private fun saveWorkspaceFlags(policy: WorkspaceRulesPolicy) {
        runCatching {
            val obj = JSONObject().apply {
                put("activeProfileId", policy.activeProfileId.name)
                put("version", policy.version)
                put("preserveLockedRegions", policy.preserveLockedRegions)
                put("requireExifOrientationFix", policy.requireExifOrientationFix)
                put("excludePersonalPhotosFromCodeExports", policy.excludePersonalPhotosFromCodeExports)
            }
            workspaceFlagsFile.writeText(obj.toString(2), Charsets.UTF_8)
        }
    }

    private fun loadStateOrDefault(): Pair<RestrictionProfileId, Map<RestrictionProfileId, RestrictionProfileState>> {
        if (!stateFile.exists()) {
            val def = createDefaultSnapshot()
            return def.activeProfileId to def.profiles
        }
        return runCatching {
            val root = JSONObject(stateFile.readText(Charsets.UTF_8))
            val activeId = RestrictionProfileId.entries.firstOrNull {
                it.name == root.optString("activeProfileId")
            } ?: RestrictionProfileId.FAMILIAR
            val profilesObj = root.optJSONObject("profiles") ?: JSONObject()
            val map = mutableMapOf<RestrictionProfileId, RestrictionProfileState>()
            RestrictionProfileId.entries.forEach { pid ->
                val pJson = profilesObj.optJSONObject(pid.name)
                map[pid] = if (pJson != null) decodeProfileState(pid, pJson) else defaultProfileState(pid)
            }
            activeId to map
        }.getOrElse {
            val def = createDefaultSnapshot()
            def.activeProfileId to def.profiles
        }
    }

    private fun encodeProfileState(st: RestrictionProfileState): JSONObject {
        val arr = JSONArray()
        st.rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("description", r.description)
                    put("scope", r.scope.name)
                    put("violationAction", r.violationAction.name)
                    put("enabled", r.enabled)
                    put("blockedTerms", JSONArray(r.blockedTerms))
                    if (r.maxNumericLimit != null) {
                        put("maxNumericLimit", r.maxNumericLimit.toDouble())
                    }
                    put("version", r.version)
                    put("isCustom", r.isCustom)
                }
            )
        }
        return JSONObject().apply {
            put("version", st.version)
            put("updatedAtMillis", st.updatedAtMillis)
            put("rules", arr)
        }
    }

    private fun decodeProfileState(pid: RestrictionProfileId, obj: JSONObject): RestrictionProfileState {
        val arr = obj.optJSONArray("rules") ?: return defaultProfileState(pid)
        val rules = mutableListOf<EditableRestrictionRule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val scope = RuleScope.entries.firstOrNull { it.name == o.optString("scope") } ?: RuleScope.PROMPT
            val action = ViolationAction.entries.firstOrNull { it.name == o.optString("violationAction") }
                ?: ViolationAction.BLOCK_EXECUTION
            val termsArr = o.optJSONArray("blockedTerms")
            val terms = buildList {
                if (termsArr != null) {
                    for (t in 0 until termsArr.length()) {
                        val s = termsArr.optString(t).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val limit = if (o.has("maxNumericLimit") && !o.isNull("maxNumericLimit")) {
                o.optDouble("maxNumericLimit").toFloat()
            } else {
                null
            }
            val isCustom = o.optBoolean("isCustom", id.startsWith("custom_"))
            rules += EditableRestrictionRule(
                id = id,
                title = o.optString("title"),
                description = o.optString("description"),
                scope = scope,
                violationAction = action,
                enabled = o.optBoolean("enabled", true),
                blockedTerms = terms,
                maxNumericLimit = limit,
                version = o.optInt("version", 1),
                isCustom = isCustom
            )
        }
        return RestrictionProfileState(
            profileId = pid,
            rules = rules.ifEmpty { defaultProfileState(pid).rules },
            version = obj.optInt("version", 1),
            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
        )
    }

    private fun appendAuditLog(
        profileId: RestrictionProfileId,
        ruleId: String,
        action: String,
        author: String,
        accepted: Boolean,
        versionAfter: Int,
        detail: String
    ): RuleChangeLogEntry {
        val entry = RuleChangeLogEntry(
            entryId = "rlog_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            timestampMillis = System.currentTimeMillis(),
            profileId = profileId,
            ruleId = ruleId,
            action = action,
            author = author.trim().ifBlank { "usuario_local" },
            accepted = accepted,
            versionAfter = versionAfter,
            detail = detail
        )
        val arr = if (auditLogFile.exists()) {
            runCatching { JSONArray(auditLogFile.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }
        } else {
            JSONArray()
        }
        arr.put(
            JSONObject().apply {
                put("entryId", entry.entryId)
                put("timestampMillis", entry.timestampMillis)
                put("profileId", entry.profileId.name)
                put("ruleId", entry.ruleId)
                put("action", entry.action)
                put("author", entry.author)
                put("accepted", entry.accepted)
                put("versionAfter", entry.versionAfter)
                put("detail", entry.detail)
            }
        )
        auditLogFile.writeText(arr.toString(2), Charsets.UTF_8)
        return entry
    }

    private fun loadAuditLog(): List<RuleChangeLogEntry> {
        if (!auditLogFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(auditLogFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<RuleChangeLogEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val pid = RestrictionProfileId.entries.firstOrNull { it.name == o.optString("profileId") }
                ?: RestrictionProfileId.FAMILIAR
            list += RuleChangeLogEntry(
                entryId = o.optString("entryId"),
                timestampMillis = o.optLong("timestampMillis"),
                profileId = pid,
                ruleId = o.optString("ruleId"),
                action = o.optString("action"),
                author = o.optString("author"),
                accepted = o.optBoolean("accepted", true),
                versionAfter = o.optInt("versionAfter", 1),
                detail = o.optString("detail")
            )
        }
        return list.sortedByDescending { it.timestampMillis }
    }
}
