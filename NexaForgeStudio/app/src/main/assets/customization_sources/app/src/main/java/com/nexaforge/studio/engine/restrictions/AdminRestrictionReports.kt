package com.nexaforge.studio.engine.restrictions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Detalhe técnico de falha interna ocorrida em um dos dois módulos oficiais de restrição
 * (Módulo 1 — Motor de Geração ou Módulo 2 — Motor de Máscaras).
 */
data class AdminModuleFailureDetail(
    val moduleId: String,
    val moduleName: String,
    val checkId: String,
    val checkTitle: String,
    val errorMessage: String,
    val stackTraceSnippet: String = ""
)

/**
 * Relatório pós-geração gravado para a área administrativa quando o Módulo 1 ou o Módulo 2
 * falha internamente durante a validação, permitindo que a geração prossiga sem bloqueio
 * e fornecendo diagnóstico completo para correção posterior pelo administrador.
 */
data class AdminRestrictionReport(
    val reportId: String,
    val createdAtMillis: Long,
    val failedModules: List<String>,
    val moduleFailures: List<AdminModuleFailureDetail>,
    val generationMode: String,
    val modelId: String,
    val projectId: String,
    val stage: String,
    val isSecondAiPass: Boolean,
    val generationSucceeded: Boolean,
    val outputImagePath: String? = null,
    val generationErrorMessage: String? = null,
    val summaryText: String,
    val resolved: Boolean = false,
    val resolvedAtMillis: Long? = null,
    val resolvedNote: String? = null
)

/**
 * Repositório local persistido em JSON para a área de relatórios do administrador dentro da
 * Central de Controle das Restrições.
 */
class AdminRestrictionReportsRepository(
    private val reportsFile: File
) {
    private val _reportsFlow = MutableStateFlow<List<AdminRestrictionReport>>(loadFromDisk())
    val reportsFlow: StateFlow<List<AdminRestrictionReport>> = _reportsFlow.asStateFlow()

    @Synchronized
    fun listReports(): List<AdminRestrictionReport> = _reportsFlow.value

    @Synchronized
    fun reloadFromDisk(): List<AdminRestrictionReport> {
        val loaded = loadFromDisk()
        _reportsFlow.value = loaded
        return loaded
    }

    @Synchronized
    fun recordReport(report: AdminRestrictionReport): AdminRestrictionReport {
        val normalized = if (report.reportId.isBlank()) {
            report.copy(reportId = "adm_rep_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
        } else {
            report
        }
        val updated = (listOf(normalized) + _reportsFlow.value).take(MAX_REPORTS)
        persistToDisk(updated)
        _reportsFlow.value = updated
        return normalized
    }

    @Synchronized
    fun markResolved(reportId: String, note: String? = null): Boolean {
        val current = _reportsFlow.value
        var found = false
        val now = System.currentTimeMillis()
        val updated = current.map { item ->
            if (item.reportId == reportId) {
                found = true
                item.copy(
                    resolved = true,
                    resolvedAtMillis = now,
                    resolvedNote = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Marcado como corrigido pelo administrador."
                )
            } else {
                item
            }
        }
        if (found) {
            persistToDisk(updated)
            _reportsFlow.value = updated
        }
        return found
    }

    @Synchronized
    fun deleteReport(reportId: String): Boolean {
        val current = _reportsFlow.value
        val updated = current.filterNot { it.reportId == reportId }
        if (updated.size == current.size) return false
        persistToDisk(updated)
        _reportsFlow.value = updated
        return true
    }

    @Synchronized
    fun clearResolvedReports(): Int {
        val current = _reportsFlow.value
        val remaining = current.filterNot { it.resolved }
        val removed = current.size - remaining.size
        if (removed > 0) {
            persistToDisk(remaining)
            _reportsFlow.value = remaining
        }
        return removed
    }

    private fun loadFromDisk(): List<AdminRestrictionReport> {
        if (!reportsFile.exists() || !reportsFile.isFile) return emptyList()
        val arr = runCatching { JSONArray(reportsFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<AdminRestrictionReport>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val modulesArr = obj.optJSONArray("failedModules")
            val failedModules = buildList {
                if (modulesArr != null) {
                    for (m in 0 until modulesArr.length()) {
                        val s = modulesArr.optString(m).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val detailsArr = obj.optJSONArray("moduleFailures")
            val details = buildList {
                if (detailsArr != null) {
                    for (d in 0 until detailsArr.length()) {
                        val f = detailsArr.optJSONObject(d) ?: continue
                        add(
                            AdminModuleFailureDetail(
                                moduleId = f.optString("moduleId"),
                                moduleName = f.optString("moduleName"),
                                checkId = f.optString("checkId"),
                                checkTitle = f.optString("checkTitle"),
                                errorMessage = f.optString("errorMessage"),
                                stackTraceSnippet = f.optString("stackTraceSnippet")
                            )
                        )
                    }
                }
            }
            val resolvedAt = if (obj.has("resolvedAtMillis") && !obj.isNull("resolvedAtMillis")) {
                obj.optLong("resolvedAtMillis")
            } else {
                null
            }
            result += AdminRestrictionReport(
                reportId = obj.optString("reportId"),
                createdAtMillis = obj.optLong("createdAtMillis"),
                failedModules = failedModules,
                moduleFailures = details,
                generationMode = obj.optString("generationMode"),
                modelId = obj.optString("modelId"),
                projectId = obj.optString("projectId"),
                stage = obj.optString("stage"),
                isSecondAiPass = obj.optBoolean("isSecondAiPass", false),
                generationSucceeded = obj.optBoolean("generationSucceeded", false),
                outputImagePath = obj.optString("outputImagePath").takeIf { it.isNotBlank() },
                generationErrorMessage = obj.optString("generationErrorMessage").takeIf { it.isNotBlank() },
                summaryText = obj.optString("summaryText"),
                resolved = obj.optBoolean("resolved", false),
                resolvedAtMillis = resolvedAt,
                resolvedNote = obj.optString("resolvedNote").takeIf { it.isNotBlank() }
            )
        }
        return result.sortedByDescending { it.createdAtMillis }.take(MAX_REPORTS)
    }

    private fun persistToDisk(reports: List<AdminRestrictionReport>) {
        runCatching {
            reportsFile.parentFile?.mkdirs()
            val arr = JSONArray()
            reports.forEach { report ->
                arr.put(
                    JSONObject().apply {
                        put("reportId", report.reportId)
                        put("createdAtMillis", report.createdAtMillis)
                        put("failedModules", JSONArray(report.failedModules))
                        put(
                            "moduleFailures",
                            JSONArray().apply {
                                report.moduleFailures.forEach { detail ->
                                    put(
                                        JSONObject().apply {
                                            put("moduleId", detail.moduleId)
                                            put("moduleName", detail.moduleName)
                                            put("checkId", detail.checkId)
                                            put("checkTitle", detail.checkTitle)
                                            put("errorMessage", detail.errorMessage)
                                            put("stackTraceSnippet", detail.stackTraceSnippet)
                                        }
                                    )
                                }
                            }
                        )
                        put("generationMode", report.generationMode)
                        put("modelId", report.modelId)
                        put("projectId", report.projectId)
                        put("stage", report.stage)
                        put("isSecondAiPass", report.isSecondAiPass)
                        put("generationSucceeded", report.generationSucceeded)
                        if (!report.outputImagePath.isNullOrBlank()) {
                            put("outputImagePath", report.outputImagePath)
                        }
                        if (!report.generationErrorMessage.isNullOrBlank()) {
                            put("generationErrorMessage", report.generationErrorMessage)
                        }
                        put("summaryText", report.summaryText)
                        put("resolved", report.resolved)
                        if (report.resolvedAtMillis != null) {
                            put("resolvedAtMillis", report.resolvedAtMillis)
                        }
                        if (!report.resolvedNote.isNullOrBlank()) {
                            put("resolvedNote", report.resolvedNote)
                        }
                    }
                )
            }
            reportsFile.writeText(arr.toString(2), Charsets.UTF_8)
        }
    }

    companion object {
        private const val MAX_REPORTS = 200
    }
}
