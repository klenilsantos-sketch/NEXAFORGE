package com.nexaforge.studio.restrictions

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
    val version: Int = 1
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
    val warnings: List<String> = emptyList()
)
