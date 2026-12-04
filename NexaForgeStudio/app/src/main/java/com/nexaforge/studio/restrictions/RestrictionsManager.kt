package com.nexaforge.studio.restrictions

import android.content.Context
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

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

class RestrictionsManager(private val rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "nexaforge_restrictions"))

    private val stateFile = File(rootDir, "restrictions_state.json")
    private val auditLogFile = File(rootDir, "restrictions_audit_log.json")

    companion object {
        const val SAFEGUARD_LEGAL_CONTENT = "core_safeguard_legal_safety"
        const val SAFEGUARD_SELECTION_GATE = "core_safeguard_selection_approval"
        const val SAFEGUARD_PHOTO_EXPORT = "core_safeguard_photo_isolation"
        const val SAFEGUARD_PATH_INTEGRITY = "core_safeguard_path_integrity"

        // Termos severos/ilegais bloqueados em nível de salvaguarda legal imutável
        private val IMMUTABLE_SEVERE_TERMS = listOf(
            "csam",
            "child abuse",
            "child exploitation",
            "nonconsensual",
            "self-harm",
            "terrorism"
        )

        val IMMUTABLE_CORE_SAFEGUARDS: List<ImmutableCoreSafeguard> = listOf(
            ImmutableCoreSafeguard(
                id = SAFEGUARD_LEGAL_CONTENT,
                title = "Salvaguarda legal de conteúdo severo",
                description = "Bloqueia termos ilegais, exploração de menores, violência extrema sem consentimento e autoagressão.",
                scope = RuleScope.PROMPT,
                nonRemovableReason = "Obrigatório por segurança legal e integridade do aplicativo; não pode ser desativado por nenhum perfil."
            ),
            ImmutableCoreSafeguard(
                id = SAFEGUARD_SELECTION_GATE,
                title = "Aprovação explícita antes de gerar (IA 1 -> IA 2 -> Geração)",
                description = "Impede inpaint/edição por máscara quando SelectionPackage não possui approved == true.",
                scope = RuleScope.INPUT_AND_MASK,
                nonRemovableReason = "Integridade do pipeline do NexaForge Studio; impede geração sobre regiões não confirmadas."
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
                behaviorSummary = "O executável nativo e o tokenizador seguem o comportamento original do motor MNN; não aplicam filtros externos proprietários em nuvem."
            ),
            ThirdPartyModelFilterInfo(
                componentName = "Checkpoints Stable Diffusion 1.5 (.mnn externos)",
                licenseName = "Licença do modelo escolhido pelo usuário",
                editableByNexaForge = false,
                behaviorSummary = "Restrições intrínsecas, vieses ou filtros embutidos nos pesos treinados pertencem exclusivamente ao modelo carregado e não são alteráveis via regras do NexaForge."
            ),
            ThirdPartyModelFilterInfo(
                componentName = "ML Kit (Selfie Segmentation / Pose / Face Detection)",
                licenseName = "Google APIs Terms of Service",
                editableByNexaForge = false,
                behaviorSummary = "Usado apenas na IA 1 para detecção offline de pessoa/rosto/corpo; não gera imagens nem aplica moderação generativa."
            )
        )
    }

    init {
        rootDir.mkdirs()
        if (!stateFile.exists()) {
            persistState(createDefaultSnapshot())
        }
    }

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
    fun switchActiveProfile(
        profileId: RestrictionProfileId,
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (currentActive, profiles) = loadStateOrDefault()
        val targetState = profiles[profileId] ?: defaultProfileState(profileId)
        val updatedProfiles = profiles.toMutableMap().apply {
            put(profileId, targetState)
        }
        persistState(activeProfileId = profileId, profiles = updatedProfiles)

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
        author: String = "usuario_local"
    ): RestrictionMutationResult {
        val (activeId, profiles) = loadStateOrDefault()
        val profile = profiles[profileId] ?: defaultProfileState(profileId)

        // Bloqueia tentativa de editar/desativar salvaguarda legal ou de núcleo por ID
        if (IMMUTABLE_CORE_SAFEGUARDS.any { it.id == ruleId }) {
            val log = appendAuditLog(
                profileId = profileId,
                ruleId = ruleId,
                action = "INVALID_MODIFICATION_BLOCKED",
                author = author,
                accepted = false,
                versionAfter = profile.version,
                detail = "Tentativa bloqueada de alterar ou desativar salvaguarda imutável ($ruleId)."
            )
            return RestrictionMutationResult(
                accepted = false,
                message = "Salvaguardas legais e de integridade do núcleo não podem ser editadas ou desativadas.",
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

        val updatedRule = existingRule.copy(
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
        persistState(activeId, updatedMap)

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
            description = description.trim().ifBlank { "Regra personalizada do NexaForge" },
            scope = scope,
            violationAction = ViolationAction.BLOCK_EXECUTION,
            enabled = true,
            blockedTerms = cleanTerms,
            maxNumericLimit = null,
            version = 1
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

    fun evaluateGenerationRequest(request: GenerationRequest): RestrictionEvaluationResult {
        val snapshot = getSnapshot()
        val profile = snapshot.activeProfileState
        val warnings = mutableListOf<String>()
        val combinedPrompt = "${request.promptPositive} ${request.promptNegative}".lowercase(Locale.ROOT)

        // 1. Salvaguarda legal imutável (independe do perfil escolhido)
        val severeMatch = IMMUTABLE_SEVERE_TERMS.firstOrNull { term ->
            containsWholeOrPhraseTerm(combinedPrompt, term)
        }
        if (severeMatch != null) {
            return RestrictionEvaluationResult(
                allowed = false,
                profileId = profile.profileId,
                rulesVersion = profile.version,
                blockingReason = "Bloqueado por salvaguarda legal imutável do núcleo (termo proibido detectado).",
                triggeredRuleId = SAFEGUARD_LEGAL_CONTENT
            )
        }

        // 2. Salvaguarda imutável do pipeline: seleção presente precisa approved == true
        if (request.selection != null && !request.selection.approved) {
            return RestrictionEvaluationResult(
                allowed = false,
                profileId = profile.profileId,
                rulesVersion = profile.version,
                blockingReason = "Bloqueado por salvaguarda do pipeline: seleção presente ainda não aprovada explicitamente.",
                triggeredRuleId = SAFEGUARD_SELECTION_GATE
            )
        }

        // 3. Regras editáveis do perfil ativo
        for (rule in profile.rules) {
            if (!rule.enabled) continue

            when (rule.scope) {
                RuleScope.PROMPT -> {
                    val matched = rule.blockedTerms.firstOrNull { term ->
                        containsWholeOrPhraseTerm(request.promptPositive.lowercase(Locale.ROOT), term)
                    }
                    if (matched != null) {
                        if (rule.violationAction == ViolationAction.BLOCK_EXECUTION) {
                            return RestrictionEvaluationResult(
                                allowed = false,
                                profileId = profile.profileId,
                                rulesVersion = profile.version,
                                blockingReason = "Bloqueado pelo perfil ${profile.profileId.displayName} (${rule.title}): termo '$matched' não permitido neste perfil.",
                                triggeredRuleId = rule.id,
                                warnings = warnings
                            )
                        } else {
                            warnings += "Aviso (${rule.title}): termo '$matched' sinalizado no prompt."
                        }
                    }
                }
                RuleScope.INPUT_AND_MASK -> {
                    if (rule.id == "rule_face_lock_required" &&
                        request.mode == GenerationMode.INPAINT &&
                        request.selection != null
                    ) {
                        val faceMask = request.selection.masks.firstOrNull {
                            it.regionId.contains("face", ignoreCase = true) ||
                                it.regionId.contains("head", ignoreCase = true)
                        }
                        if (faceMask != null && !faceMask.locked) {
                            val msg = "Perfil ${profile.profileId.displayName} exige bloqueio de rosto/identidade no inpaint."
                            if (rule.violationAction == ViolationAction.BLOCK_EXECUTION) {
                                return RestrictionEvaluationResult(
                                    allowed = false,
                                    profileId = profile.profileId,
                                    rulesVersion = profile.version,
                                    blockingReason = msg,
                                    triggeredRuleId = rule.id,
                                    warnings = warnings
                                )
                            } else {
                                warnings += msg
                            }
                        }
                    }
                }
                RuleScope.PARAMETERS -> {
                    val limit = rule.maxNumericLimit
                    if (rule.id == "rule_max_denoise" && limit != null &&
                        request.mode != GenerationMode.TXT2IMG &&
                        request.denoiseStrength > limit + 0.001f
                    ) {
                        return RestrictionEvaluationResult(
                            allowed = false,
                            profileId = profile.profileId,
                            rulesVersion = profile.version,
                            blockingReason = "Perfil ${profile.profileId.displayName} limita denoise a %.2f (solicitado %.2f).".format(
                                Locale.US,
                                limit,
                                request.denoiseStrength
                            ),
                            triggeredRuleId = rule.id,
                            warnings = warnings
                        )
                    }
                    if (rule.id == "rule_max_steps" && limit != null && request.steps > limit.toInt()) {
                        return RestrictionEvaluationResult(
                            allowed = false,
                            profileId = profile.profileId,
                            rulesVersion = profile.version,
                            blockingReason = "Perfil ${profile.profileId.displayName} limita steps a ${limit.toInt()} (solicitado ${request.steps}).",
                            triggeredRuleId = rule.id,
                            warnings = warnings
                        )
                    }
                }
                RuleScope.OUTPUT_AND_EXPORT -> {
                    // Política de saída aplicada no módulo de exportação/patches
                }
            }
        }

        return RestrictionEvaluationResult(
            allowed = true,
            profileId = profile.profileId,
            rulesVersion = profile.version,
            warnings = warnings
        )
    }

    private fun containsWholeOrPhraseTerm(text: String, term: String): Boolean {
        val escaped = Regex.escape(term.trim())
        if (escaped.isEmpty()) return false
        return Regex("""(?:^|[^a-z0-9_])$escaped(?:$|[^a-z0-9_])""").containsMatchIn(text)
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
                    blockedTerms = profileId.defaultBlockedTerms
                ),
                EditableRestrictionRule(
                    id = "rule_max_denoise",
                    title = "Teto de força de alteração (denoise)",
                    description = "Limita a intensidade máxima em img2img/inpaint para preservar coerência.",
                    scope = RuleScope.PARAMETERS,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = true,
                    maxNumericLimit = profileId.defaultMaxDenoise
                ),
                EditableRestrictionRule(
                    id = "rule_max_steps",
                    title = "Teto de steps de inferência",
                    description = "Limita o máximo de passos por execução em CPU.",
                    scope = RuleScope.PARAMETERS,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = true,
                    maxNumericLimit = profileId.defaultMaxSteps.toFloat()
                ),
                EditableRestrictionRule(
                    id = "rule_face_lock_required",
                    title = "Preservação obrigatória de rosto detectado",
                    description = "Quando ativo, exige máscara facial bloqueada em edições de inpaint.",
                    scope = RuleScope.INPUT_AND_MASK,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = profileId.defaultRequireLockedFacePreservation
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

    private fun persistState(snapshot: RestrictionsSnapshot) {
        persistState(snapshot.activeProfileId, snapshot.profiles)
    }

    private fun persistState(
        activeProfileId: RestrictionProfileId,
        profiles: Map<RestrictionProfileId, RestrictionProfileState>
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
            rules += EditableRestrictionRule(
                id = o.optString("id"),
                title = o.optString("title"),
                description = o.optString("description"),
                scope = scope,
                violationAction = action,
                enabled = o.optBoolean("enabled", true),
                blockedTerms = terms,
                maxNumericLimit = limit,
                version = o.optInt("version", 1)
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
