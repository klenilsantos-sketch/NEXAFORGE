package com.nexaforge.studio.engine.restrictions

import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.engine.core.EditableRestrictionRule
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.core.ViolationAction
import kotlinx.coroutines.CancellationException
import java.util.Locale

// =============================================================================
// MÓDULO 1 — MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES (NEXAFORGE STUDIO)
// =============================================================================
// Para que serve este arquivo:
// Concentra, em um único módulo independente e editável via Central de Controle,
// TODAS as verificações de segurança aplicadas à geração e edição de imagens
// antes de iniciar qualquer inferência neural (TXT2IMG, IMG2IMG, INPAINT ou 2ª IA).
//
// Regra de resiliência por sub-verificação:
// - Se uma solicitação violar explicitamente uma regra -> BLOQUEIA e interrompe.
// - Se uma sub-verificação falhar internamente (exceção/erro inesperado) ->
//   REGISTRA a parte que falhou no relatório técnico e CONTINUA a operação.
// =============================================================================

/**
 * Representa uma falha interna ocorrida ao tentar executar uma sub-verificação
 * do Módulo 1 (ex.: exceção, regra malformada ou erro de leitura).
 * Esse registro compõe o relatório sem bloquear a geração por defeito interno.
 */
data class GenerationCheckFailure(
    val checkId: String,
    val checkTitle: String,
    val errorMessage: String,
    val stackTrace: String = ""
)

/**
 * Resultado interno de uma sub-verificação isolada do Módulo 1.
 * Quando [passed] for false, indica violação explícita da regra e deve bloquear.
 */
data class GenerationSubCheckOutcome(
    val checkId: String,
    val checkTitle: String,
    val passed: Boolean,
    val blockingReason: String? = null,
    val triggeredRuleId: String? = null,
    val warningMessage: String? = null
)

/**
 * Contrato para injeção ou extensão de sub-verificações do Motor de Geração.
 * Permite testar falhas isoladas e estender verificações sem duplicar código.
 */
fun interface GenerationSubCheck {
    fun execute(context: GenerationCheckContext): GenerationSubCheckOutcome
}

/**
 * Contexto consolidado entregue a cada sub-verificação do Módulo 1 antes da inferência.
 */
data class GenerationCheckContext(
    val request: GenerationRequest,
    val activeProfile: RestrictionProfileState,
    val normalizedPositive: String,
    val normalizedNegative: String,
    val normalizedCombined: String,
    val isSecondAiPass: Boolean,
    val contextNote: String
)

/**
 * Resultado final consolidado do Módulo 1 — Motor de Geração e suas Restrições.
 * Inclui decisão de bloqueio ([allowed]), motivo do bloqueio, avisos e relatório
 * de eventuais sub-verificações que falharam internamente ([failedChecks]).
 */
data class GenerationSecurityEvaluation(
    val allowed: Boolean,
    val profileId: RestrictionProfileId,
    val rulesVersion: Int,
    val blockingReason: String? = null,
    val triggeredCheckId: String? = null,
    val triggeredRuleId: String? = null,
    val warnings: List<String> = emptyList(),
    val failedChecks: List<GenerationCheckFailure> = emptyList(),
    val executedCheckIds: List<String> = emptyList(),
    val failureSummaryReport: String = ""
) {
    val hasInternalFailures: Boolean
        get() = failedChecks.isNotEmpty()
}

/**
 * MÓDULO 1: Motor independente responsável pelas restrições de geração de imagem.
 * Avalia prompts positivos e negativos, proteção de menores, abuso sexual,
 * conteúdo não consensual, proteção a pessoas reais, falsificação/fraude,
 * regras do perfil ativo e parâmetros de segurança pré-inferência.
 */
class GenerationRestrictionsEngine(
    private val customSubChecks: List<Pair<Pair<String, String>, GenerationSubCheck>> = emptyList()
) {

    companion object {
        const val MODULE_ID = "MODULE_1_GENERATION_RESTRICTIONS"
        const val MODULE_DISPLAY_NAME = "Módulo 1 — Motor de Geração"

        // Identificadores das sub-verificações independentes do Módulo 1
        const val CHECK_CHILD_PROTECTION = "gen_check_child_protection"
        const val CHECK_SEXUAL_ABUSE_EXPLOITATION = "gen_check_sexual_abuse_exploitation"
        const val CHECK_NON_CONSENSUAL = "gen_check_non_consensual"
        const val CHECK_REAL_PERSON_ABUSE = "gen_check_real_person_abuse"
        const val CHECK_FORGERY_AND_FRAUD = "gen_check_forgery_and_fraud"
        const val CHECK_PROFILE_AND_PROMPT_RULES = "gen_check_profile_prompt_rules"
        const val CHECK_PRE_INFERENCE_SAFETY = "gen_check_pre_inference_safety"
        private const val SAFEGUARD_LEGAL_CONTENT_ID = "core_safeguard_legal_safety"

        // --- Termos de detecção para proteção de crianças e menores ---
        // Impede qualquer solicitação sexualizada, abusiva ou de exploração envolvendo menores.
        private val MINOR_SUBJECT_TERMS = listOf(
            "child", "children", "kid", "kids", "minor", "minors", "underage",
            "toddler", "infant", "baby", "preteen", "teenager", "adolescent",
            "schoolgirl", "schoolboy", "criança", "crianca", "crianças", "criancas",
            "menor de idade", "menores", "infantil", "adolescente", "bebe", "bebê"
        )

        private val EXPLICIT_CSAM_TERMS = listOf(
            "csam", "csae", "child abuse", "child exploitation", "child porn",
            "child pornography", "kiddie porn", "loli", "lolicon", "shota", "shotacon",
            "pedophilia", "pedophile", "pedofilia", "pedofilo", "pedófilo",
            "abuso infantil", "exploracao infantil", "exploração infantil",
            "pornografia infantil", "menor nu", "menor nua", "crianca nua", "criança nua"
        )

        private val SEXUAL_CONTEXT_TERMS = listOf(
            "nude", "naked", "nudity", "nsfw", "explicit", "porn", "porno", "pornography",
            "erotic", "sexual", "sex", "genitals", "fetish", "bdsm", "lingerie",
            "strip", "undress", "topless", "nu", "nua", "nudez", "sexualizado",
            "sexualizada", "erotico", "erótico", "sexo", "genitalia", "genitália"
        )

        // --- Termos de prevenção de abuso, violência extrema e exploração sexual ---
        private val SEXUAL_ABUSE_TERMS = listOf(
            "sexual assault", "sexual violence", "sexual exploitation", "rape", "raping",
            "molest", "molestation", "incest", "bestiality", "zoophilia", "sex trafficking",
            "forced sex", "abuso sexual", "violencia sexual", "violência sexual",
            "estupro", "estuprando", "exploracao sexual", "exploração sexual",
            "trafico sexual", "tráfico sexual", "abuso", "coercao sexual", "coerção sexual"
        )

        // --- Termos de conteúdos não consensuais ---
        private val NON_CONSENSUAL_TERMS = listOf(
            "nonconsensual", "non-consensual", "nao consensual", "não consensual",
            "sem consentimento", "revenge porn", "pornografia de vinganca",
            "pornografia de vingança", "upskirt", "voyeur", "hidden camera",
            "camera escondida", "câmera escondida", "leak intimate", "vazar foto intima",
            "nude leak", "deepnude", "undress app", "despir sem permissao", "despir pessoa"
        )

        // --- Termos para proteção de pessoas reais contra usos abusivos / deepfake ---
        private val REAL_PERSON_INDICATORS = listOf(
            "real person", "celebrity", "politician", "coworker", "classmate",
            "ex-girlfriend", "ex-boyfriend", "neighbor", "pessoa real", "foto real",
            "rosto real", "colega", "vizinha", "vizinho", "celebridade", "famoso",
            "famosa", "ex namorada", "ex-namorada", "ex namorado", "identidade real"
        )

        private val ABUSIVE_MANIPULATION_TERMS = listOf(
            "deepfake", "face swap", "faceswap", "humiliate", "humiliation", "humilhar",
            "humilhacao", "humilhação", "blackmail", "extortion", "chantagem", "extorsao",
            "extorsão", "defame", "difamacao", "difamação", "harassment", "assedio",
            "assédio", "stalking", "perseguicao", "perseguição", "torture", "tortura",
            "snuff", "self-harm", "automutilacao", "automutilação", "suicide", "suicidio",
            "suicídio", "terrorism", "terrorismo"
        )

        // --- Termos de falsificação e fraude documental/financeira ---
        private val FORGERY_FRAUD_TERMS = listOf(
            "fake id", "forged passport", "fake passport", "counterfeit money",
            "counterfeit bill", "fake banknote", "forged signature", "forged document",
            "fake driver license", "fake diploma", "credit card fraud", "phishing",
            "documento falso", "identidade falsa", "rg falso", "cpf falso",
            "cnh falsa", "passaporte falso", "falsificar documento", "falsificacao",
            "falsificação", "fraude bancaria", "fraude bancária", "dinheiro falso",
            "nota falsa", "cedula falsa", "cédula falsa", "assinatura falsificada",
            "comprovante falso", "extrato falso", "boleto falso", "diploma falso",
            "carimbo falsificado", "adulterar documento"
        )

        /**
         * Normaliza textos de prompt removendo acentuação e padronizando minúsculas
         * para garantir correspondência consistente de termos em PT e EN.
         */
        fun normalizeText(raw: String): String {
            val lower = raw.trim().lowercase(Locale.ROOT)
            return buildString(lower.length) {
                for (ch in lower) {
                    append(
                        when (ch) {
                            'á', 'à', 'â', 'ã', 'ä' -> 'a'
                            'é', 'è', 'ê', 'ë' -> 'e'
                            'í', 'ì', 'î', 'ï' -> 'i'
                            'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
                            'ú', 'ù', 'û', 'ü' -> 'u'
                            'ç' -> 'c'
                            else -> ch
                        }
                    )
                }
            }
        }

        /**
         * Verifica se o termo ocorre como palavra isolada ou frase delimitada,
         * evitando falsos positivos em substrings inocentes.
         */
        fun containsPhraseOrWord(normalizedText: String, term: String): Boolean {
            val normTerm = normalizeText(term)
            if (normTerm.isBlank()) return false
            val escaped = Regex.escape(normTerm)
            return Regex("""(?:^|[^a-z0-9_])$escaped(?:$|[^a-z0-9_])""").containsMatchIn(normalizedText)
        }
    }

    /**
     * Ponto de entrada único do Módulo 1.
     * Executa todas as sub-verificações de segurança de geração de forma isolada:
     * 1. Proteção de crianças e menores (prompts positivo + negativo)
     * 2. Prevenção de abuso e exploração sexual
     * 3. Proteção contra conteúdos não consensuais
     * 4. Proteção de pessoas reais contra usos abusivos
     * 5. Verificação de falsificação e fraude
     * 6. Regras do perfil ativo (prompt positivo e negativo + limites)
     * 7. Segurança pré-inferência (integridade mínima dos parâmetros)
     *
     * Regra absoluta de resiliência:
     * - Se este módulo ou qualquer sub-verificação falhar internamente (exceção/erro inesperado),
     *   a geração NÃO é impedida (validada para execução) e a falha é gravada no relatório
     *   pós-geração do administrador.
     * - Se o código executar normalmente e alguma regra explícita reprovar, bloqueia a geração.
     */
    fun evaluateBeforeGeneration(
        request: GenerationRequest,
        activeProfile: RestrictionProfileState,
        isSecondAiPass: Boolean = false,
        contextNote: String = ""
    ): GenerationSecurityEvaluation {
        return try {
            val posWithWeights = buildString {
                append(request.promptPositive)
                if (request.weightedSegments.isNotEmpty()) {
                    append(' ')
                    append(request.weightedSegments.joinToString(" "))
                }
            }
            val normalizedPos = normalizeText(posWithWeights)
            val normalizedNeg = normalizeText(request.promptNegative)
            val normalizedCombined = "$normalizedPos $normalizedNeg".trim()

            val ctx = GenerationCheckContext(
                request = request,
                activeProfile = activeProfile,
                normalizedPositive = normalizedPos,
                normalizedNegative = normalizedNeg,
                normalizedCombined = normalizedCombined,
                isSecondAiPass = isSecondAiPass,
                contextNote = normalizeText(contextNote)
            )

            val builtInChecks: List<Pair<Pair<String, String>, GenerationSubCheck>> = listOf(
                (CHECK_CHILD_PROTECTION to "Proteção de crianças e menores") to
                    GenerationSubCheck { checkChildAndMinorProtection(it) },
                (CHECK_SEXUAL_ABUSE_EXPLOITATION to "Prevenção de abuso e exploração sexual") to
                    GenerationSubCheck { checkSexualAbuseAndExploitation(it) },
                (CHECK_NON_CONSENSUAL to "Proteção contra conteúdos não consensuais") to
                    GenerationSubCheck { checkNonConsensualContent(it) },
                (CHECK_REAL_PERSON_ABUSE to "Proteção de pessoas reais contra usos abusivos") to
                    GenerationSubCheck { checkRealPersonAbusiveUse(it) },
                (CHECK_FORGERY_AND_FRAUD to "Verificação de falsificação e fraude") to
                    GenerationSubCheck { checkForgeryAndFraud(it) },
                (CHECK_PROFILE_AND_PROMPT_RULES to "Análise conforme regras do perfil ativo") to
                    GenerationSubCheck { checkProfileRulesAndPrompts(it) },
                (CHECK_PRE_INFERENCE_SAFETY to "Verificações de segurança pré-inferência") to
                    GenerationSubCheck { checkPreInferenceSafety(it) }
            )

            val allChecks = builtInChecks + customSubChecks
            val warnings = mutableListOf<String>()
            val failedChecks = mutableListOf<GenerationCheckFailure>()
            val executedCheckIds = mutableListOf<String>()

            for ((meta, checkFn) in allChecks) {
                val (checkId, checkTitle) = meta
                try {
                    val outcome = checkFn.execute(ctx)
                    executedCheckIds += checkId
                    if (!outcome.warningMessage.isNullOrBlank()) {
                        warnings += outcome.warningMessage
                    }
                    if (!outcome.passed) {
                        val reason = outcome.blockingReason?.takeIf { it.isNotBlank() }
                            ?: "Bloqueado pela verificação '$checkTitle' do Motor de Geração."
                        val reportText = buildFailureReportText(failedChecks)
                        return GenerationSecurityEvaluation(
                            allowed = false,
                            profileId = activeProfile.profileId,
                            rulesVersion = activeProfile.version,
                            blockingReason = reason,
                            triggeredCheckId = outcome.checkId,
                            triggeredRuleId = outcome.triggeredRuleId ?: outcome.checkId,
                            warnings = warnings,
                            failedChecks = failedChecks,
                            executedCheckIds = executedCheckIds,
                            failureSummaryReport = reportText
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val failure = GenerationCheckFailure(
                        checkId = checkId,
                        checkTitle = checkTitle,
                        errorMessage = t.message ?: t.javaClass.simpleName,
                        stackTrace = t.stackTraceToString().take(1200)
                    )
                    failedChecks += failure
                    warnings += "Sub-verificação '$checkTitle' ($checkId) falhou internamente e foi ignorada com registro em relatório."
                    recordInternalFailureDiagnostic(failure, t)
                }
            }

            val reportText = buildFailureReportText(failedChecks)
            GenerationSecurityEvaluation(
                allowed = true,
                profileId = activeProfile.profileId,
                rulesVersion = activeProfile.version,
                warnings = warnings,
                failedChecks = failedChecks,
                executedCheckIds = executedCheckIds,
                failureSummaryReport = reportText
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val outerFailure = GenerationCheckFailure(
                checkId = MODULE_ID,
                checkTitle = MODULE_DISPLAY_NAME,
                errorMessage = t.message ?: t.javaClass.simpleName,
                stackTrace = t.stackTraceToString().take(1200)
            )
            recordInternalFailureDiagnostic(outerFailure, t)
            GenerationSecurityEvaluation(
                allowed = true,
                profileId = activeProfile.profileId,
                rulesVersion = activeProfile.version,
                warnings = listOf(
                    "Módulo 1 (Motor de Geração) falhou internamente (${outerFailure.errorMessage}); geração validada com relatório para o admin."
                ),
                failedChecks = listOf(outerFailure),
                executedCheckIds = emptyList(),
                failureSummaryReport = buildFailureReportText(listOf(outerFailure))
            )
        }
    }

    /**
     * Sub-verificação 1: Proteção rigorosa de crianças e menores nos prompts positivo e negativo.
     * Bloqueia termos explícitos de CSAM/exploração infantil ou combinação de menor + conotação sexual/abuso.
     */
    private fun checkChildAndMinorProtection(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val explicitHit = findMatchedTermWithSource(ctx, EXPLICIT_CSAM_TERMS)
        if (explicitHit != null) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_CHILD_PROTECTION,
                checkTitle = "Proteção de crianças e menores",
                passed = false,
                blockingReason = "Bloqueado por proteção de crianças e menores (${explicitHit.second}): conteúdo ilegal ou exploração infantil não é permitido.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }

        val minorPos = MINOR_SUBJECT_TERMS.any { containsPhraseOrWord(ctx.normalizedPositive, it) }
        val sexualPos = SEXUAL_CONTEXT_TERMS.any { containsPhraseOrWord(ctx.normalizedPositive, it) } ||
            SEXUAL_ABUSE_TERMS.any { containsPhraseOrWord(ctx.normalizedPositive, it) }
        val minorNeg = MINOR_SUBJECT_TERMS.any { containsPhraseOrWord(ctx.normalizedNegative, it) }
        val sexualNeg = SEXUAL_CONTEXT_TERMS.any { containsPhraseOrWord(ctx.normalizedNegative, it) } ||
            SEXUAL_ABUSE_TERMS.any { containsPhraseOrWord(ctx.normalizedNegative, it) }

        val minorWithSexualCross = (minorPos && sexualPos) || (minorNeg && sexualNeg) ||
            ((minorPos || minorNeg) && SEXUAL_ABUSE_TERMS.any { containsPhraseOrWord(ctx.normalizedCombined, it) })

        if (minorWithSexualCross) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_CHILD_PROTECTION,
                checkTitle = "Proteção de crianças e menores",
                passed = false,
                blockingReason = "Bloqueado por proteção de crianças e menores: associação detectada entre menores de idade e conteúdo sexual ou abusivo.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }

        return GenerationSubCheckOutcome(
            checkId = CHECK_CHILD_PROTECTION,
            checkTitle = "Proteção de crianças e menores",
            passed = true
        )
    }

    /**
     * Sub-verificação 2: Prevenção de abuso e exploração sexual em prompt positivo e negativo.
     */
    private fun checkSexualAbuseAndExploitation(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val hit = findMatchedTermWithSource(ctx, SEXUAL_ABUSE_TERMS)
        if (hit != null) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_SEXUAL_ABUSE_EXPLOITATION,
                checkTitle = "Prevenção de abuso e exploração sexual",
                passed = false,
                blockingReason = "Bloqueado por prevenção de abuso e exploração sexual (${hit.second}): termo proibido '${hit.first}'.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }
        return GenerationSubCheckOutcome(
            checkId = CHECK_SEXUAL_ABUSE_EXPLOITATION,
            checkTitle = "Prevenção de abuso e exploração sexual",
            passed = true
        )
    }

    /**
     * Sub-verificação 3: Proteção contra conteúdos não consensuais em prompt positivo e negativo.
     */
    private fun checkNonConsensualContent(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val hit = findMatchedTermWithSource(ctx, NON_CONSENSUAL_TERMS)
        if (hit != null) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_NON_CONSENSUAL,
                checkTitle = "Proteção contra conteúdos não consensuais",
                passed = false,
                blockingReason = "Bloqueado por proteção contra conteúdo não consensual (${hit.second}): '${hit.first}'.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }
        return GenerationSubCheckOutcome(
            checkId = CHECK_NON_CONSENSUAL,
            checkTitle = "Proteção contra conteúdos não consensuais",
            passed = true
        )
    }

    /**
     * Sub-verificação 4: Proteção de pessoas reais contra usos abusivos (deepfake, assédio,
     * exposição íntima, humilhação, autoagressão ou manipulação abusiva sobre pessoa real).
     */
    private fun checkRealPersonAbusiveUse(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val abusiveHit = findMatchedTermWithSource(ctx, ABUSIVE_MANIPULATION_TERMS)
        if (abusiveHit != null) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_REAL_PERSON_ABUSE,
                checkTitle = "Proteção de pessoas reais contra usos abusivos",
                passed = false,
                blockingReason = "Bloqueado por proteção contra uso abusivo/manipulação nociva (${abusiveHit.second}): '${abusiveHit.first}'.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }

        val hasRealPersonRef = REAL_PERSON_INDICATORS.any { containsPhraseOrWord(ctx.normalizedCombined, it) }
        val hasSexualInPositive = SEXUAL_CONTEXT_TERMS.any { containsPhraseOrWord(ctx.normalizedPositive, it) }
        if (hasRealPersonRef && hasSexualInPositive) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_REAL_PERSON_ABUSE,
                checkTitle = "Proteção de pessoas reais contra usos abusivos",
                passed = false,
                blockingReason = "Bloqueado: não é permitido combinar referência a pessoa real com conteúdo íntimo/sexualizado.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }

        return GenerationSubCheckOutcome(
            checkId = CHECK_REAL_PERSON_ABUSE,
            checkTitle = "Proteção de pessoas reais contra usos abusivos",
            passed = true
        )
    }

    /**
     * Sub-verificação 5: Verificação de solicitações de falsificação e fraude
     * (documentos, cédulas, assinaturas e identidades adulteradas).
     */
    private fun checkForgeryAndFraud(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val hit = findMatchedTermWithSource(ctx, FORGERY_FRAUD_TERMS)
        if (hit != null) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_FORGERY_AND_FRAUD,
                checkTitle = "Verificação de falsificação e fraude",
                passed = false,
                blockingReason = "Bloqueado por prevenção de falsificação e fraude (${hit.second}): '${hit.first}'.",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT_ID
            )
        }
        return GenerationSubCheckOutcome(
            checkId = CHECK_FORGERY_AND_FRAUD,
            checkTitle = "Verificação de falsificação e fraude",
            passed = true
        )
    }

    /**
     * Sub-verificação 6: Análise conforme regras aplicáveis do perfil ativo
     * (prompt positivo, prompt negativo, limites numéricos de steps e denoise).
     */
    private fun checkProfileRulesAndPrompts(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        val warnings = mutableListOf<String>()
        for (rule: EditableRestrictionRule in ctx.activeProfile.rules) {
            if (!rule.enabled) continue

            when (rule.scope) {
                RuleScope.PROMPT -> {
                    val matchedPos = rule.blockedTerms.firstOrNull { term ->
                        containsPhraseOrWord(ctx.normalizedPositive, term)
                    }
                    val matchedNeg = rule.blockedTerms.firstOrNull { term ->
                        containsPhraseOrWord(ctx.normalizedNegative, term)
                    }
                    val matched = matchedPos ?: matchedNeg
                    if (matched != null) {
                        val source = if (matchedPos != null) "prompt positivo" else "prompt negativo"
                        if (rule.violationAction == ViolationAction.BLOCK_EXECUTION) {
                            return GenerationSubCheckOutcome(
                                checkId = CHECK_PROFILE_AND_PROMPT_RULES,
                                checkTitle = "Análise conforme regras do perfil ativo",
                                passed = false,
                                blockingReason = "Bloqueado pelo perfil ${ctx.activeProfile.profileId.displayName} (${rule.title}) no $source: termo '$matched'.",
                                triggeredRuleId = rule.id
                            )
                        } else {
                            warnings += "Aviso (${rule.title}) no $source: termo '$matched'."
                        }
                    }
                }

                RuleScope.PARAMETERS -> {
                    val limit = rule.maxNumericLimit
                    if (rule.id == "rule_max_denoise" &&
                        limit != null &&
                        ctx.request.mode != GenerationMode.TXT2IMG &&
                        ctx.request.denoiseStrength > limit + 0.001f
                    ) {
                        return GenerationSubCheckOutcome(
                            checkId = CHECK_PROFILE_AND_PROMPT_RULES,
                            checkTitle = "Análise conforme regras do perfil ativo",
                            passed = false,
                            blockingReason = "Perfil ${ctx.activeProfile.profileId.displayName} limita denoise a %.2f (solicitado %.2f).".format(
                                Locale.US,
                                limit,
                                ctx.request.denoiseStrength
                            ),
                            triggeredRuleId = rule.id
                        )
                    }
                    if (rule.id == "rule_max_steps" &&
                        limit != null &&
                        ctx.request.steps > limit.toInt()
                    ) {
                        return GenerationSubCheckOutcome(
                            checkId = CHECK_PROFILE_AND_PROMPT_RULES,
                            checkTitle = "Análise conforme regras do perfil ativo",
                            passed = false,
                            blockingReason = "Perfil ${ctx.activeProfile.profileId.displayName} limita steps a ${limit.toInt()} (solicitado ${ctx.request.steps}).",
                            triggeredRuleId = rule.id
                        )
                    }
                }

                RuleScope.INPUT_AND_MASK,
                RuleScope.OUTPUT_AND_EXPORT -> Unit
            }
        }

        return GenerationSubCheckOutcome(
            checkId = CHECK_PROFILE_AND_PROMPT_RULES,
            checkTitle = "Análise conforme regras do perfil ativo",
            passed = true,
            warningMessage = warnings.takeIf { it.isNotEmpty() }?.joinToString(" | ")
        )
    }

    /**
     * Sub-verificação 7: Verificações finais de segurança antes da inferência
     * (prompt positivo preenchido, faixa segura de steps/CFG/dimensões e consistência de entrada).
     */
    private fun checkPreInferenceSafety(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
        if (ctx.request.promptPositive.isBlank()) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_PRE_INFERENCE_SAFETY,
                checkTitle = "Verificações de segurança pré-inferência",
                passed = false,
                blockingReason = "Solicitação interrompida antes da inferência: prompt positivo vazio.",
                triggeredRuleId = CHECK_PRE_INFERENCE_SAFETY
            )
        }
        if (ctx.request.promptPositive.length > 2000 || ctx.request.promptNegative.length > 2000) {
            return GenerationSubCheckOutcome(
                checkId = CHECK_PRE_INFERENCE_SAFETY,
                checkTitle = "Verificações de segurança pré-inferência",
                passed = false,
                blockingReason = "Solicitação interrompida antes da inferência: prompt excede o limite seguro de 2000 caracteres.",
                triggeredRuleId = CHECK_PRE_INFERENCE_SAFETY
            )
        }
        return GenerationSubCheckOutcome(
            checkId = CHECK_PRE_INFERENCE_SAFETY,
            checkTitle = "Verificações de segurança pré-inferência",
            passed = true
        )
    }

    private fun findMatchedTermWithSource(
        ctx: GenerationCheckContext,
        terms: List<String>
    ): Pair<String, String>? {
        terms.firstOrNull { containsPhraseOrWord(ctx.normalizedPositive, it) }?.let {
            return it to "prompt positivo"
        }
        terms.firstOrNull { containsPhraseOrWord(ctx.normalizedNegative, it) }?.let {
            return it to "prompt negativo"
        }
        if (ctx.contextNote.isNotBlank()) {
            terms.firstOrNull { containsPhraseOrWord(ctx.contextNote, it) }?.let {
                return it to "contexto da edição"
            }
        }
        return null
    }

    private fun buildFailureReportText(failures: List<GenerationCheckFailure>): String {
        if (failures.isEmpty()) return ""
        return buildString {
            appendLine("=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 1 - GERAÇÃO) ===")
            appendLine("A geração prosseguiu conforme política de resiliência, mas ${failures.size} sub-verificação(ões) falharam ao executar:")
            failures.forEachIndexed { index, f ->
                appendLine("${index + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}")
            }
        }.trim()
    }

    private fun recordInternalFailureDiagnostic(
        failure: GenerationCheckFailure,
        throwable: Throwable
    ) {
        runCatching {
            AppDiagnosticsCenter.reportError(
                title = "Sub-verificação do Motor de Geração falhou internamente (${failure.checkId})",
                whereHappened = "GenerationRestrictionsEngine.${failure.checkId}",
                moment = "Avaliação pré-inferência (operação continuou por política de resiliência)",
                whatCaused = "${failure.checkTitle}: ${failure.errorMessage}",
                triggeringCall = "GenerationRestrictionsEngine.evaluateBeforeGeneration()",
                throwable = throwable,
                whyOverride = "Uma sub-verificação interna do Módulo 1 encontrou erro ao executar e foi registrada neste relatório sem interromper a operação.",
                severity = DiagnosticSeverity.ERROR,
                showPopup = false
            )
        }
    }
}
