package com.nexaforge.studio.core.diagnostics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class DiagnosticSeverity(val label: String) {
    ERROR("Erro de Execução"),
    EXECUTION_MISMATCH("Falha Silenciosa / Não Executado"),
    BLOCKED_BY_RULE("Bloqueio por Regra / Validação"),
    CRASH("Falha Crítica Inesperada (Crash)")
}

data class DiagnosticErrorReport(
    val id: String,
    val timestampMillis: Long,
    val severity: DiagnosticSeverity,
    val title: String,
    val whereHappened: String,
    val whenHappened: String,
    val whyHappened: String,
    val whatCaused: String,
    val triggeringCall: String,
    val technicalDetails: String
) {
    fun toCopyableReportText(): String {
        return buildString {
            appendLine("=== RELATÓRIO DE DIAGNÓSTICO NEXAFORGE STUDIO ===")
            appendLine("ID: $id")
            appendLine("Severidade: ${severity.label}")
            appendLine("Título: $title")
            appendLine()
            appendLine("1. AONDE FOI QUE ACONTECEU AQUELE ERRO:")
            appendLine(whereHappened)
            appendLine()
            appendLine("2. EM QUE MOMENTO FOI QUE ACONTECEU:")
            appendLine(whenHappened)
            appendLine()
            appendLine("3. POR QUE QUE ELE ACONTECEU:")
            appendLine(whyHappened)
            appendLine()
            appendLine("4. O QUE FOI QUE CAUSOU AQUELE ERRO:")
            appendLine(whatCaused)
            appendLine()
            appendLine("5. QUAL O CHAMADO QUE CAUSOU AQUELE ERRO:")
            appendLine(triggeringCall)
            if (technicalDetails.isNotBlank()) {
                appendLine()
                appendLine("--- DETALHES TÉCNICOS / LOGS ---")
                appendLine(technicalDetails)
            }
            append("=== FIM DO RELATÓRIO ===")
        }
    }
}

data class DiagnosticsUiState(
    val activeReport: DiagnosticErrorReport? = null,
    val isHistoryOpen: Boolean = false,
    val selectedHistoryReport: DiagnosticErrorReport? = null,
    val history: List<DiagnosticErrorReport> = emptyList()
)

object DiagnosticCauseExplainer {

    fun explainCause(
        whatCaused: String,
        whereHappened: String,
        moment: String,
        throwable: Throwable? = null,
        customWhy: String? = null
    ): String {
        if (!customWhy.isNullOrBlank()) {
            return customWhy.trim()
        }

        val combined = buildString {
            append(whatCaused).append(' ')
            append(whereHappened).append(' ')
            append(moment).append(' ')
            append(throwable?.javaClass?.name.orEmpty()).append(' ')
            append(throwable?.message.orEmpty())
        }.lowercase(Locale.ROOT)

        return when {
            combined.contains("libstable_diffusion_core.so") -> {
                "O executável nativo MNN Stable Diffusion (libstable_diffusion_core.so) não foi empacotado em jniLibs/arm64-v8a ou não pôde ser executado no dispositivo. Sem esse binário C++, a inferência local de imagem não inicia."
            }
            throwable is UnsatisfiedLinkError || combined.contains("libnexaforge_native.so") || combined.contains("unsatisfiedlinkerror") -> {
                "A biblioteca C++/JNI nativa (libnexaforge_native.so) falhou ao carregar para a arquitetura ABI do aparelho. Verifique se o APK foi compilado com suporte arm64-v8a / NDK."
            }
            combined.contains("vae_encoder.mnn") -> {
                "O modo IMG2IMG ou INPAINT exige o arquivo vae_encoder.mnn dentro do pacote do modelo SD 1.5 selecionado. Sem ele, apenas TXT2IMG pode rodar."
            }
            combined.contains("tokenizer.mtok") || combined.contains("unet.mnn") || combined.contains("clip_v2.mnn") || combined.contains("vae_decoder.mnn") || combined.contains("nenhum pacote sd 1.5") || combined.contains("incompleto") -> {
                "Os pesos locais do modelo Stable Diffusion 1.5 MNN estão ausentes ou incompletos no armazenamento privado (files/models/sd15/<id>/). É necessário concluir o download ou copiar todos os arquivos .mnn e tokenizadores."
            }
            combined.contains("outofmemoryerror") || combined.contains("código 137") || combined.contains("encerrou durante carregamento dos pesos") || combined.contains("verifique ram") -> {
                "Provável esgotamento de memória RAM física (alvo 4 GB) durante o carregamento do grafo neural MNN ou decodificação de bitmap grande, fazendo o sistema encerrar o processo ou rejeitar a alocação."
            }
            combined.contains("não respondeu /health") || combined.contains("timeout aguardando backend") || combined.contains("connection refused") || combined.contains("127.0.0.1") -> {
                "O servidor HTTP/SSE local do backend MNN em 127.0.0.1 não respondeu a tempo ou caiu durante a inicialização, interrompendo a comunicação loopback."
            }
            combined.contains("sse encerrou sem evento complete") || combined.contains("sem produzir arquivo") || combined.contains("arquivo vazio") || combined.contains("não trouxe imagem codificada") || combined.contains("não retornou imagem") -> {
                "A execução foi interrompida ou concluiu sem gravar os bytes finais da imagem em disco. Isso caracteriza uma falha de integridade da execução (o fluxo não entregou o artefato esperado)."
            }
            combined.contains("não foi aprovada") || combined.contains("não aprovada") || combined.contains("seleção precisa ser aprovada") || combined.contains("approved") -> {
                "O pipeline exige aprovação explícita da máscara na etapa de Seleção ou Refinamento (IA 1 -> Máscara -> Aprovação -> Geração) antes de liberar a geração/inpaint."
            }
            combined.contains("salvaguarda legal") || combined.contains("salvaguarda do motor") || combined.contains("bloqueado pelo perfil") || combined.contains("não podem ser editadas") || combined.contains("não podem ser excluídas") -> {
                "Uma regra ativa ou salvaguarda imutável do Motor Central de Geração e Edição interceptou a operação por segurança ou conformidade do perfil configurado."
            }
            combined.contains("travessia") || combined.contains("fora da raiz") || combined.contains("securityexception") -> {
                "A barreira de segurança de arquivos bloqueou um caminho inválido ou tentativa de acesso fora do armazenamento privado permitido."
            }
            combined.contains("sha-256") || combined.contains("integridade falhou") || combined.contains("corrompido") -> {
                "A verificação criptográfica SHA-256 detectou divergência entre o manifesto salvo e os arquivos em disco, evitando restauração de snapshot alterado ou corrompido."
            }
            combined.contains("validação") || combined.contains("chave") || combined.contains("parênteses") || combined.contains("json") || combined.contains("sintaxe") -> {
                "O validador estático detectou erro de sintaxe ou regra estrutural no código/configuração editado, bloqueando a aplicação para não quebrar o workspace."
            }
            combined.contains("unknownhostexception") || combined.contains("connectexception") || combined.contains("http 4") || combined.contains("http 5") -> {
                "Falha de rede ou servidor ao tentar baixar pesos gratuitos do catálogo offline. Verifique a conexão de internet apenas durante o download do modelo."
            }
            combined.contains("mediastore") || combined.contains("permissão") || combined.contains("permission") -> {
                "O Android negou acesso de leitura/gravação ao armazenamento ou URI selecionada. Conceda a permissão solicitada ou reimporte a foto pelo Photo Picker."
            }
            throwable is NullPointerException -> {
                "Uma referência esperada estava nula em tempo de execução neste ponto do fluxo."
            }
            throwable is IllegalStateException -> {
                "O componente recebeu uma chamada em um estado operacional inválido ou com pré-condição obrigatória não atendida."
            }
            throwable is IllegalArgumentException -> {
                "Um parâmetro passado para a função estava fora dos limites permitidos ou em formato inválido."
            }
            else -> {
                "Não foi possível determinar automaticamente a causa raiz exata além da falha reportada; consulte o campo 'O que causou', o chamado e os detalhes técnicos abaixo."
            }
        }
    }
}

object AppDiagnosticsCenter {

    private const val MAX_HISTORY = 40
    private const val DEDUP_WINDOW_MS = 1500L

    private val lock = Any()
    private val _uiState = MutableStateFlow(DiagnosticsUiState())
    val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

    @Volatile
    private var diagnosticsDir: File? = null

    @Volatile
    private var uncaughtHandlerInstalled = false

    @Volatile
    private var previousUncaughtHandler: Thread.UncaughtExceptionHandler? = null

    private var lastSignature: String? = null
    private var lastReportedAtMs: Long = 0L

    fun init(context: Context) {
        val dir = File(context.filesDir, "nexaforge_diagnostics").apply { mkdirs() }
        synchronized(lock) {
            diagnosticsDir = dir
            val loaded = loadHistoryFromDisk(dir)
            val crashedPending = loaded.firstOrNull { it.severity == DiagnosticSeverity.CRASH && !wasCrashAcknowledged(dir, it.id) }
            _uiState.update {
                it.copy(
                    history = loaded,
                    activeReport = it.activeReport ?: crashedPending
                )
            }
        }
    }

    fun initForTest(storageDir: File) {
        storageDir.mkdirs()
        synchronized(lock) {
            diagnosticsDir = storageDir
            lastSignature = null
            lastReportedAtMs = 0L
            val loaded = loadHistoryFromDisk(storageDir)
            _uiState.value = DiagnosticsUiState(history = loaded)
        }
    }

    fun resetForTest() {
        synchronized(lock) {
            lastSignature = null
            lastReportedAtMs = 0L
            diagnosticsDir?.let { dir ->
                File(dir, "reports_history.json").delete()
                File(dir, "acknowledged_crash_id.txt").delete()
            }
            _uiState.value = DiagnosticsUiState()
        }
    }

    fun installUncaughtExceptionHandler() {
        if (uncaughtHandlerInstalled) return
        synchronized(lock) {
            if (uncaughtHandlerInstalled) return
            val existing = Thread.getDefaultUncaughtExceptionHandler()
            previousUncaughtHandler = existing
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val topFrame = findRelevantCallerFrame(throwable.stackTrace)
                    reportError(
                        title = "Falha crítica inesperada na thread ${thread.name}",
                        whereHappened = topFrame ?: "Thread JVM '${thread.name}'",
                        moment = "Execução do aplicativo (${throwable.javaClass.simpleName})",
                        whatCaused = "${throwable.javaClass.simpleName}: ${throwable.message ?: "Exceção não tratada"}",
                        triggeringCall = buildCallChain(
                            explicitCall = "Thread '${thread.name}' lançou ${throwable.javaClass.simpleName}",
                            stackTrace = throwable.stackTrace
                        ),
                        throwable = throwable,
                        severity = DiagnosticSeverity.CRASH,
                        showPopup = true
                    )
                }
                previousUncaughtHandler?.uncaughtException(thread, throwable)
            }
            uncaughtHandlerInstalled = true
        }
    }

    fun reportError(
        title: String,
        whereHappened: String,
        moment: String,
        whatCaused: String,
        triggeringCall: String,
        throwable: Throwable? = null,
        whyOverride: String? = null,
        recentLogs: List<String> = emptyList(),
        severity: DiagnosticSeverity = DiagnosticSeverity.ERROR,
        showPopup: Boolean = true
    ): DiagnosticErrorReport? {
        if (throwable is CancellationException) return null

        val now = System.currentTimeMillis()
        val cleanWhere = whereHappened.trim().ifBlank { "Local não especificado" }
        val cleanCause = whatCaused.trim().ifBlank {
            throwable?.message ?: throwable?.javaClass?.simpleName ?: "Erro sem mensagem descritiva"
        }
        val cleanCall = buildCallChain(
            explicitCall = triggeringCall,
            stackTrace = throwable?.stackTrace ?: Thread.currentThread().stackTrace
        )

        val formattedTime = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(now))
        val cleanMoment = "$formattedTime • ${moment.trim().ifBlank { "Operação em andamento" }}"
        val whyText = DiagnosticCauseExplainer.explainCause(
            whatCaused = cleanCause,
            whereHappened = cleanWhere,
            moment = moment,
            throwable = throwable,
            customWhy = whyOverride
        )

        val techDetails = buildString {
            if (recentLogs.isNotEmpty()) {
                appendLine("[Logs recentes]")
                recentLogs.takeLast(12).forEach { appendLine(it) }
                appendLine()
            }
            if (throwable != null) {
                appendLine("[StackTrace]")
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                append(sw.toString().take(3500))
            }
        }.trim()

        val sig = "$cleanWhere|$cleanCause|${triggeringCall.trim()}"
        synchronized(lock) {
            if (sig == lastSignature && (now - lastReportedAtMs) < DEDUP_WINDOW_MS) {
                return _uiState.value.history.firstOrNull()
            }
            lastSignature = sig
            lastReportedAtMs = now

            val report = DiagnosticErrorReport(
                id = "diag_${now}_${UUID.randomUUID().toString().take(4)}",
                timestampMillis = now,
                severity = severity,
                title = title.trim().ifBlank { severity.label },
                whereHappened = cleanWhere,
                whenHappened = cleanMoment,
                whyHappened = whyText,
                whatCaused = cleanCause,
                triggeringCall = cleanCall,
                technicalDetails = techDetails
            )

            val updatedHistory = (listOf(report) + _uiState.value.history).take(MAX_HISTORY)
            _uiState.update { state ->
                state.copy(
                    activeReport = if (showPopup) report else state.activeReport,
                    history = updatedHistory
                )
            }
            diagnosticsDir?.let { persistHistoryToDisk(it, updatedHistory) }
            return report
        }
    }

    fun reportExecutionMismatch(
        title: String,
        whereHappened: String,
        moment: String,
        expectedOutcome: String,
        actualOutcome: String,
        triggeringCall: String,
        recentLogs: List<String> = emptyList()
    ): DiagnosticErrorReport? {
        return reportError(
            title = title,
            whereHappened = whereHappened,
            moment = moment,
            whatCaused = "Esperado: $expectedOutcome | Observado: $actualOutcome",
            triggeringCall = triggeringCall,
            whyOverride = "O código não executou o que deveria entregar ($expectedOutcome), encerrando ou retornando em estado divergente ($actualOutcome).",
            recentLogs = recentLogs,
            severity = DiagnosticSeverity.EXECUTION_MISMATCH,
            showPopup = true
        )
    }

    fun reportRuleBlock(
        title: String,
        whereHappened: String,
        moment: String,
        blockingReason: String,
        triggeringCall: String,
        ruleId: String? = null,
        throwable: Throwable? = null
    ): DiagnosticErrorReport? {
        val why = if (!ruleId.isNullOrBlank()) {
            "A execução foi interrompida pela regra/salvaguarda '$ruleId' integrada ao núcleo do aplicativo: $blockingReason"
        } else {
            blockingReason
        }
        return reportError(
            title = title,
            whereHappened = whereHappened,
            moment = moment,
            whatCaused = blockingReason,
            triggeringCall = triggeringCall,
            throwable = throwable,
            whyOverride = why,
            severity = DiagnosticSeverity.BLOCKED_BY_RULE,
            showPopup = true
        )
    }

    fun dismissActive() {
        synchronized(lock) {
            val active = _uiState.value.activeReport
            if (active?.severity == DiagnosticSeverity.CRASH) {
                diagnosticsDir?.let { markCrashAcknowledged(it, active.id) }
            }
            _uiState.update { it.copy(activeReport = null) }
        }
    }

    fun openHistory() {
        _uiState.update { state ->
            state.copy(
                isHistoryOpen = true,
                selectedHistoryReport = state.selectedHistoryReport ?: state.history.firstOrNull()
            )
        }
    }

    fun closeHistory() {
        _uiState.update { it.copy(isHistoryOpen = false) }
    }

    fun selectHistoryReport(reportId: String) {
        _uiState.update { state ->
            state.copy(selectedHistoryReport = state.history.firstOrNull { it.id == reportId })
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            diagnosticsDir?.let { dir ->
                File(dir, "reports_history.json").delete()
            }
            _uiState.update {
                it.copy(
                    history = emptyList(),
                    selectedHistoryReport = null,
                    activeReport = null
                )
            }
        }
    }

    private fun buildCallChain(
        explicitCall: String,
        stackTrace: Array<StackTraceElement>?
    ): String {
        val cleanExplicit = explicitCall.trim().ifBlank { "Chamado não informado" }
        val appFrames = stackTrace.orEmpty()
            .filter { el ->
                el.className.startsWith("com.nexaforge.studio") &&
                    !el.className.contains("AppDiagnosticsCenter") &&
                    !el.className.contains("DiagnosticCauseExplainer")
            }
            .take(4)
            .map { el ->
                val shortClass = el.className.substringAfterLast('.')
                "$shortClass.${el.methodName}(linha ${el.lineNumber})"
            }
        return if (appFrames.isEmpty()) {
            cleanExplicit
        } else {
            "$cleanExplicit\nPilha: ${appFrames.joinToString(" <- ")}"
        }
    }

    private fun findRelevantCallerFrame(stackTrace: Array<StackTraceElement>?): String? {
        val frame = stackTrace.orEmpty().firstOrNull {
            it.className.startsWith("com.nexaforge.studio")
        } ?: stackTrace?.firstOrNull()
        return frame?.let { "${it.className.substringAfterLast('.')}.${it.methodName} (linha ${it.lineNumber})" }
    }

    private fun persistHistoryToDisk(dir: File, history: List<DiagnosticErrorReport>) {
        runCatching {
            val arr = JSONArray()
            history.forEach { r ->
                arr.put(
                    JSONObject().apply {
                        put("id", r.id)
                        put("timestampMillis", r.timestampMillis)
                        put("severity", r.severity.name)
                        put("title", r.title)
                        put("whereHappened", r.whereHappened)
                        put("whenHappened", r.whenHappened)
                        put("whyHappened", r.whyHappened)
                        put("whatCaused", r.whatCaused)
                        put("triggeringCall", r.triggeringCall)
                        put("technicalDetails", r.technicalDetails)
                    }
                )
            }
            File(dir, "reports_history.json").writeText(arr.toString(2), Charsets.UTF_8)
        }
    }

    private fun loadHistoryFromDisk(dir: File): List<DiagnosticErrorReport> {
        val file = File(dir, "reports_history.json")
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val sev = DiagnosticSeverity.entries.firstOrNull {
                        it.name == obj.optString("severity")
                    } ?: DiagnosticSeverity.ERROR
                    add(
                        DiagnosticErrorReport(
                            id = obj.getString("id"),
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            severity = sev,
                            title = obj.optString("title", sev.label),
                            whereHappened = obj.optString("whereHappened", "Indisponível"),
                            whenHappened = obj.optString("whenHappened", "Indisponível"),
                            whyHappened = obj.optString("whyHappened", "Indisponível"),
                            whatCaused = obj.optString("whatCaused", "Indisponível"),
                            triggeringCall = obj.optString("triggeringCall", "Indisponível"),
                            technicalDetails = obj.optString("technicalDetails", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun markCrashAcknowledged(dir: File, id: String) {
        runCatching {
            File(dir, "acknowledged_crash_id.txt").writeText(id, Charsets.UTF_8)
        }
    }

    private fun wasCrashAcknowledged(dir: File, id: String): Boolean {
        return runCatching {
            val f = File(dir, "acknowledged_crash_id.txt")
            f.isFile && f.readText(Charsets.UTF_8).trim() == id
        }.getOrDefault(false)
    }
}
