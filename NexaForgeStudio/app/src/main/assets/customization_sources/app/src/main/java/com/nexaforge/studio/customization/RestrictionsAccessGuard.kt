package com.nexaforge.studio.customization

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class RestrictionsAuthStep {
    LOCKED,
    STEP_1_CONFIRMATION,
    STEP_2_AUTHENTICATION,
    STEP_3_UNLOCKED
}

enum class RestrictionsAccessOutcome(val label: String) {
    GRANTED("Acesso liberado"),
    DENIED("Acesso negado"),
    CANCELLED("Cancelado pelo usuário"),
    SESSION_ENDED("Sessão encerrada")
}

data class RestrictionsAccessAttempt(
    val attemptId: String,
    val timestampMillis: Long,
    val attemptedUsername: String,
    val outcome: RestrictionsAccessOutcome,
    val detail: String
)

data class RestrictionsAccessState(
    val step: RestrictionsAuthStep = RestrictionsAuthStep.LOCKED,
    val isEditUnlocked: Boolean = false,
    val errorMessage: String? = null,
    val failedAttemptsCount: Int = 0,
    val unlockedAtMillis: Long? = null,
    val pendingTargetDescription: String? = null,
    val attemptHistory: List<RestrictionsAccessAttempt> = emptyList()
) {
    val isOfflineLocalOnly: Boolean
        get() = true
}

/**
 * Guardião local 100% offline para proteção de acesso ao editor do painel RESTRIÇÕES
 * e ao código-fonte central de restrições do NexaForge Studio.
 *
 * - Não utiliza APIs externas, servidores, Firebase, bancos na nuvem ou internet.
 * - Credenciais embutidas localmente no código-fonte para uso pessoal em dispositivo único.
 * - Exige sequência explícita em 3 etapas antes de liberar o modo de edição:
 *   1) Confirmação de risco
 *   2) Autenticação local (usuário e senha)
 *   3) Liberação da sessão de edição (revogada ao sair)
 */
class RestrictionsAccessGuard(
    private val historyFile: File? = null
) {

    private var currentState: RestrictionsAccessState = RestrictionsAccessState(
        attemptHistory = loadHistoryFromDisk()
    )

    fun getState(): RestrictionsAccessState = currentState

    fun isUnlocked(): Boolean =
        currentState.step == RestrictionsAuthStep.STEP_3_UNLOCKED && currentState.isEditUnlocked

    /**
     * Etapa 1 — Solicita confirmação antes de exibir o login local.
     */
    fun beginEditAuthorization(targetDescription: String = "Código central das restrições"): RestrictionsAccessState {
        if (isUnlocked()) {
            return currentState
        }
        currentState = currentState.copy(
            step = RestrictionsAuthStep.STEP_1_CONFIRMATION,
            isEditUnlocked = false,
            errorMessage = null,
            pendingTargetDescription = targetDescription
        )
        return currentState
    }

    /**
     * Cancela na Etapa 1 sem liberar o editor e registra no histórico local.
     */
    fun cancelConfirmation(): RestrictionsAccessState {
        val updatedHistory = appendAttempt(
            attemptedUsername = "",
            outcome = RestrictionsAccessOutcome.CANCELLED,
            detail = "Confirmação inicial cancelada pelo usuário."
        )
        currentState = currentState.copy(
            step = RestrictionsAuthStep.LOCKED,
            isEditUnlocked = false,
            errorMessage = null,
            pendingTargetDescription = null,
            attemptHistory = updatedHistory
        )
        return currentState
    }

    /**
     * Avança da Etapa 1 para a Etapa 2 (autenticação local com usuário e senha).
     */
    fun proceedToAuthentication(): RestrictionsAccessState {
        if (currentState.step != RestrictionsAuthStep.STEP_1_CONFIRMATION) {
            return beginEditAuthorization()
        }
        currentState = currentState.copy(
            step = RestrictionsAuthStep.STEP_2_AUTHENTICATION,
            isEditUnlocked = false,
            errorMessage = null
        )
        return currentState
    }

    /**
     * Fecha a Etapa 2 sem liberar o editor.
     */
    fun cancelAuthentication(): RestrictionsAccessState {
        val updatedHistory = appendAttempt(
            attemptedUsername = "",
            outcome = RestrictionsAccessOutcome.CANCELLED,
            detail = "Autenticação local cancelada antes do envio das credenciais."
        )
        currentState = currentState.copy(
            step = RestrictionsAuthStep.LOCKED,
            isEditUnlocked = false,
            errorMessage = null,
            pendingTargetDescription = null,
            attemptHistory = updatedHistory
        )
        return currentState
    }

    /**
     * Etapa 2 -> Etapa 3: compara credenciais exclusivamente contra os valores embutidos no código-fonte.
     * Nunca armazena a senha em disco nem realiza chamadas externas.
     */
    fun authenticate(username: String, password: String): Boolean {
        if (currentState.step != RestrictionsAuthStep.STEP_2_AUTHENTICATION) {
            currentState = currentState.copy(
                errorMessage = "Confirme a Etapa 1 antes de autenticar.",
                isEditUnlocked = false
            )
            return false
        }

        val normalizedUser = username.trim()
        val userMatches = constantTimeEquals(normalizedUser, EMBEDDED_USERNAME)
        val passMatches = constantTimeEquals(password, EMBEDDED_PASSWORD)

        return if (userMatches && passMatches) {
            val now = System.currentTimeMillis()
            val target = currentState.pendingTargetDescription ?: "Código central das restrições"
            val updatedHistory = appendAttempt(
                attemptedUsername = normalizedUser,
                outcome = RestrictionsAccessOutcome.GRANTED,
                detail = "Acesso local autorizado para edição ($target)."
            )
            currentState = currentState.copy(
                step = RestrictionsAuthStep.STEP_3_UNLOCKED,
                isEditUnlocked = true,
                errorMessage = null,
                unlockedAtMillis = now,
                attemptHistory = updatedHistory
            )
            true
        } else {
            val safeUser = normalizedUser.ifBlank { "(vazio)" }
            val updatedHistory = appendAttempt(
                attemptedUsername = safeUser,
                outcome = RestrictionsAccessOutcome.DENIED,
                detail = "Acesso negado: credenciais locais incorretas para usuário '$safeUser'."
            )
            currentState = currentState.copy(
                step = RestrictionsAuthStep.STEP_2_AUTHENTICATION,
                isEditUnlocked = false,
                failedAttemptsCount = currentState.failedAttemptsCount + 1,
                errorMessage = ACCESS_DENIED_MESSAGE,
                attemptHistory = updatedHistory
            )
            false
        }
    }

    /**
     * Encerra a sessão autorizada ao sair do modo de edição ou fechar o painel RESTRIÇÕES.
     */
    fun lockSession(reason: String = "Sessão de edição de restrições encerrada."): RestrictionsAccessState {
        val wasUnlocked = isUnlocked()
        val updatedHistory = if (wasUnlocked) {
            appendAttempt(
                attemptedUsername = EMBEDDED_USERNAME,
                outcome = RestrictionsAccessOutcome.SESSION_ENDED,
                detail = reason
            )
        } else {
            currentState.attemptHistory
        }
        currentState = currentState.copy(
            step = RestrictionsAuthStep.LOCKED,
            isEditUnlocked = false,
            errorMessage = null,
            unlockedAtMillis = null,
            pendingTargetDescription = null,
            attemptHistory = updatedHistory
        )
        return currentState
    }

    private fun constantTimeEquals(provided: String, expected: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val a = digest.digest(provided.toByteArray(Charsets.UTF_8))
        digest.reset()
        val b = digest.digest(expected.toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(a, b)
    }

    private fun appendAttempt(
        attemptedUsername: String,
        outcome: RestrictionsAccessOutcome,
        detail: String
    ): List<RestrictionsAccessAttempt> {
        val entry = RestrictionsAccessAttempt(
            attemptId = "auth_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            timestampMillis = System.currentTimeMillis(),
            attemptedUsername = attemptedUsername,
            outcome = outcome,
            detail = detail
        )
        val merged = (listOf(entry) + currentState.attemptHistory).take(MAX_HISTORY_ENTRIES)
        persistHistoryToDisk(merged)
        return merged
    }

    private fun loadHistoryFromDisk(): List<RestrictionsAccessAttempt> {
        val file = historyFile ?: return emptyList()
        if (!file.exists() || !file.isFile) return emptyList()
        val arr = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<RestrictionsAccessAttempt>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val outcomeName = obj.optString("outcome", RestrictionsAccessOutcome.DENIED.name)
            val outcome = RestrictionsAccessOutcome.entries.firstOrNull { it.name == outcomeName }
                ?: RestrictionsAccessOutcome.DENIED
            list += RestrictionsAccessAttempt(
                attemptId = obj.optString("attemptId"),
                timestampMillis = obj.optLong("timestampMillis"),
                attemptedUsername = obj.optString("attemptedUsername"),
                outcome = outcome,
                detail = obj.optString("detail")
            )
        }
        return list.sortedByDescending { it.timestampMillis }.take(MAX_HISTORY_ENTRIES)
    }

    private fun persistHistoryToDisk(entries: List<RestrictionsAccessAttempt>) {
        val file = historyFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            entries.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("attemptId", item.attemptId)
                        put("timestampMillis", item.timestampMillis)
                        put("attemptedUsername", item.attemptedUsername)
                        put("outcome", item.outcome.name)
                        put("detail", item.detail)
                    }
                )
            }
            file.writeText(arr.toString(2), Charsets.UTF_8)
        }
    }

    companion object {
        // Credenciais fixas incorporadas localmente para uso pessoal em dispositivo único
        private const val EMBEDDED_USERNAME = "admin25"
        private const val EMBEDDED_PASSWORD = "251540"
        private const val MAX_HISTORY_ENTRIES = 100

        const val CONFIRMATION_MESSAGE =
            "Você realmente deseja editar o código-fonte das restrições? Alterações incorretas podem comprometer o funcionamento do aplicativo."
        const val ACCESS_DENIED_MESSAGE =
            "Acesso negado: usuário ou senha incorretos. Tente novamente."

        val CENTRAL_RESTRICTIONS_PATHS: Set<String> = setOf(
            "app/src/main/java/com/nexaforge/studio/engine/restrictions/GenerationRestrictionsEngine.kt",
            "app/src/main/java/com/nexaforge/studio/engine/restrictions/MaskRestrictionsEngine.kt",
            "app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt",
            "rules/nexaforge_rules.json",
            "rules/safeguards_core.json"
        )

        fun isCentralRestrictionsFile(relativePath: String?): Boolean {
            if (relativePath.isNullOrBlank()) return false
            val normalized = relativePath.trim().replace('\\', '/').trimStart('/')
            return normalized in CENTRAL_RESTRICTIONS_PATHS
        }
    }
}
