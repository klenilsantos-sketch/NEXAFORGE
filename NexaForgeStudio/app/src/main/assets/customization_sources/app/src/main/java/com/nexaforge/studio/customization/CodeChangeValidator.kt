package com.nexaforge.studio.customization

import org.json.JSONArray
import org.json.JSONObject

data class DiffStats(
    val additions: Int,
    val deletions: Int,
    val hasChanges: Boolean,
    val unifiedDiff: String
)

data class ValidationReport(
    val passed: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val extractedSymbols: List<String>,
    val requiresApkRebuild: Boolean,
    val suggestedStatus: ChangeLifecycleStatus
)

object CodeChangeValidator {

    fun validate(entry: CatalogFileEntry, candidateContent: String): ValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val trimmed = candidateContent.trim()

        if (trimmed.isEmpty()) {
            errors += "O conteúdo não pode ficar vazio."
        }

        try {
            SourceCatalog.normalizeRelativePath(entry.relativePath)
        } catch (t: Throwable) {
            errors += (t.message ?: "Caminho relativo inválido.")
        }

        if (SourceCatalog.containsBlockedPersonalPhotoReference(candidateContent)) {
            errors += "Referência direta a diretórios/URIs de fotos pessoais bloqueada no código/patch."
        }

        if (entry.relativePath == "rules/safeguards_core.json") {
            validateCoreSafeguards(candidateContent, errors)
        }
        if (entry.relativePath == "rules/nexaforge_rules.json") {
            validateWorkspaceRules(candidateContent, errors)
        }

        when (entry.language) {
            SourceLanguage.KOTLIN -> {
                validateBalancedDelimiters(candidateContent, "Kotlin", errors)
                if (!trimmed.contains("package ") &&
                    !trimmed.contains("fun ") &&
                    !trimmed.contains("class ") &&
                    !trimmed.contains("object ") &&
                    !trimmed.contains("interface ")
                ) {
                    warnings += "Trecho Kotlin sem declaração explícita de package/class/object/fun."
                }
            }
            SourceLanguage.CPP -> {
                validateBalancedDelimiters(candidateContent, "C++/CMake", errors)
            }
            SourceLanguage.PYTHON -> {
                validatePythonSyntax(candidateContent, errors, warnings)
            }
            SourceLanguage.JSON, SourceLanguage.RULES -> {
                validateJson(candidateContent, errors)
            }
            SourceLanguage.XML -> {
                validateXml(candidateContent, errors)
            }
            SourceLanguage.TOML -> {
                validateToml(candidateContent, errors)
            }
            SourceLanguage.MARKDOWN -> {
                if (!trimmed.contains("#") && trimmed.lines().size < 2) {
                    warnings += "Documento sem cabeçalho Markdown (#)."
                }
            }
        }

        val requiresRebuild = entry.reloadNature.requiresApkRebuild
        if (requiresRebuild) {
            warnings += "Código ${entry.language.label} exige novo build do APK para compilação e aplicação em produção."
        }

        val passed = errors.isEmpty()
        val suggestedStatus = when {
            !passed -> ChangeLifecycleStatus.SALVO
            requiresRebuild -> ChangeLifecycleStatus.VALIDADO
            else -> ChangeLifecycleStatus.VALIDADO
        }

        return ValidationReport(
            passed = passed,
            errors = errors,
            warnings = warnings,
            extractedSymbols = extractSymbols(entry.language, candidateContent),
            requiresApkRebuild = requiresRebuild,
            suggestedStatus = suggestedStatus
        )
    }

    fun buildUnifiedDiff(
        before: String,
        after: String,
        beforeLabel: String = "ativo",
        afterLabel: String = "rascunho"
    ): DiffStats {
        val aLines = if (before.isEmpty()) emptyList() else before.lines()
        val bLines = if (after.isEmpty()) emptyList() else after.lines()
        if (aLines == bLines) {
            return DiffStats(
                additions = 0,
                deletions = 0,
                hasChanges = false,
                unifiedDiff = "Sem diferenças entre as versões comparadas."
            )
        }

        // LCS line diff for concise, accurate unified diff output
        val m = aLines.size
        val n = bLines.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (aLines[i] == bLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val ops = mutableListOf<Pair<Char, String>>()
        var i = 0
        var j = 0
        var additions = 0
        var deletions = 0
        while (i < m && j < n) {
            when {
                aLines[i] == bLines[j] -> {
                    ops += ' ' to aLines[i]
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    ops += '-' to aLines[i]
                    deletions++
                    i++
                }
                else -> {
                    ops += '+' to bLines[j]
                    additions++
                    j++
                }
            }
        }
        while (i < m) {
            ops += '-' to aLines[i++]
            deletions++
        }
        while (j < n) {
            ops += '+' to bLines[j++]
            additions++
        }

        val sb = StringBuilder()
        sb.appendLine("--- $beforeLabel")
        sb.appendLine("+++ $afterLabel")
        sb.appendLine("@@ -$m +$n @@")
        ops.forEach { (prefix, line) ->
            sb.appendLine("$prefix$line")
        }

        return DiffStats(
            additions = additions,
            deletions = deletions,
            hasChanges = additions > 0 || deletions > 0,
            unifiedDiff = sb.toString().trimEnd()
        )
    }

    fun extractSymbols(language: SourceLanguage, content: String): List<String> {
        val symbols = linkedSetOf<String>()
        when (language) {
            SourceLanguage.KOTLIN -> {
                Regex("""\b(?:class|object|interface|enum\s+class)\s+([A-Za-z_][A-Za-z0-9_]*)""")
                    .findAll(content).forEach { symbols += it.groupValues[1] }
                Regex("""\bfun\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
                    .findAll(content).forEach { symbols += "fun ${it.groupValues[1]}()" }
            }
            SourceLanguage.CPP -> {
                Regex("""([A-Za-z_][A-Za-z0-9_:]*)\s*\([^;{}]*\)\s*\{""")
                    .findAll(content).forEach { symbols += "${it.groupValues[1]}()" }
            }
            SourceLanguage.PYTHON -> {
                Regex("""(?m)^\s*(?:def|class)\s+([A-Za-z_][A-Za-z0-9_]*)""")
                    .findAll(content).forEach { symbols += it.groupValues[1] }
            }
            SourceLanguage.JSON, SourceLanguage.RULES -> {
                runCatching {
                    val obj = JSONObject(content)
                    obj.keys().forEach { symbols += it }
                }
            }
            SourceLanguage.TOML -> {
                Regex("""(?m)^\[([^\]]+)]""")
                    .findAll(content).forEach { symbols += "[${it.groupValues[1]}]" }
            }
            SourceLanguage.XML -> {
                Regex("""<([A-Za-z_][A-Za-z0-9_-]*)""")
                    .findAll(content).forEach { symbols += "<${it.groupValues[1]}>" }
            }
            SourceLanguage.MARKDOWN -> {
                Regex("""(?m)^#{1,3}\s+(.+)$""")
                    .findAll(content).forEach { symbols += it.groupValues[1].trim() }
            }
        }
        return symbols.take(24)
    }

    private fun validateCoreSafeguards(content: String, errors: MutableList<String>) {
        val parsed = runCatching { JSONObject(content) }.getOrNull()
        if (parsed == null) {
            errors += "safeguards_core.json deve ser um objeto JSON válido."
            return
        }
        if (parsed.optBoolean("legalSafeguardsEditable", true)) {
            errors += "legalSafeguardsEditable não pode ser alterado para true."
        }
        val list = parsed.optJSONArray("immutableSafeguards")
        if (list == null || list.length() < 4) {
            errors += "Lista immutableSafeguards não pode ser esvaziada ou reduzida."
        }
    }

    private fun validateWorkspaceRules(content: String, errors: MutableList<String>) {
        val parsed = runCatching { JSONObject(content) }.getOrNull()
        if (parsed == null) {
            errors += "rules/nexaforge_rules.json deve ser um objeto JSON válido."
            return
        }
        val activeProfile = parsed.optString("activeProfile").trim()
        val allowedProfiles = setOf(
            "familiar",
            "cinematografico",
            "cinematográfico",
            "documentario",
            "documentário",
            "personalizado"
        )
        if (activeProfile.lowercase() !in allowedProfiles) {
            errors += "activeProfile inválido em nexaforge_rules.json: '$activeProfile'. Use Familiar, Cinematográfico, Documentário ou Personalizado."
        }
        if (parsed.optInt("version", 0) < 1) {
            errors += "Campo 'version' em nexaforge_rules.json deve ser >= 1."
        }
        val editable = parsed.optJSONObject("editableRules")
        if (editable == null) {
            errors += "Objeto 'editableRules' obrigatório em nexaforge_rules.json."
            return
        }
        listOf(
            "preserveLockedRegions",
            "requireExifOrientationFix",
            "excludePersonalPhotosFromCodeExports"
        ).forEach { key ->
            if (!editable.has(key) || editable.opt(key) !is Boolean) {
                errors += "Chave booleana '$key' obrigatória em editableRules."
            }
        }
    }

    private fun validateJson(content: String, errors: MutableList<String>) {
        val trimmed = content.trim()
        val ok = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.isSuccess
        } else {
            runCatching { JSONObject(trimmed) }.isSuccess
        }
        if (!ok) {
            errors += "JSON inválido: verifique chaves, vírgulas e aspas."
        }
    }

    private fun validateXml(content: String, errors: MutableList<String>) {
        val trimmed = content.trim()
        if (!trimmed.startsWith("<") || !trimmed.endsWith(">")) {
            errors += "XML deve iniciar com '<' e terminar com '>'."
            return
        }
        val withoutPrologAndComments = trimmed
            .replace(Regex("""<\?.*?\?>""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        val tagStack = ArrayDeque<String>()
        val tagRegex = Regex("""<(/?)([A-Za-z_][A-Za-z0-9_.:-]*)([^>]*)>""")
        var matchedAny = false
        for (match in tagRegex.findAll(withoutPrologAndComments)) {
            matchedAny = true
            val isClosing = match.groupValues[1] == "/"
            val name = match.groupValues[2]
            val tail = match.groupValues[3].trim()
            val isSelfClosing = tail.endsWith("/")
            if (isClosing) {
                if (tagStack.isEmpty() || tagStack.last() != name) {
                    errors += "Tag XML de fechamento inconsistente: </$name>."
                    return
                }
                tagStack.removeLast()
            } else if (!isSelfClosing) {
                tagStack.addLast(name)
            }
        }
        if (!matchedAny) {
            errors += "Nenhuma tag XML válida encontrada."
        } else if (tagStack.isNotEmpty()) {
            errors += "Tags XML não fechadas: ${tagStack.joinToString(", ")}."
        }
    }

    private fun validateToml(content: String, errors: MutableList<String>) {
        content.lines().forEachIndexed { idx, raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed
            val isTable = line.startsWith("[") && line.endsWith("]")
            val isKeyValue = line.contains("=") && line.substringBefore("=").trim().isNotEmpty()
            if (!isTable && !isKeyValue) {
                errors += "Linha TOML inválida (${idx + 1}): $line"
            }
        }
    }

    private fun validatePythonSyntax(
        content: String,
        errors: MutableList<String>,
        warnings: MutableList<String>
    ) {
        validateBalancedDelimiters(content, "Python", errors)
        content.lines().forEachIndexed { idx, raw ->
            if (raw.contains('\t')) {
                warnings += "Linha ${idx + 1} contém tabulação; prefira 4 espaços."
            }
            val code = raw.substringBefore('#').trim()
            if ((code.startsWith("def ") || code.startsWith("class ")) && !code.endsWith(":")) {
                errors += "Definição Python na linha ${idx + 1} sem ':' ao final."
            }
        }
    }

    private fun validateBalancedDelimiters(
        content: String,
        langLabel: String,
        errors: MutableList<String>
    ) {
        val stack = ArrayDeque<Char>()
        var inSingleQuote = false
        var inDoubleQuote = false
        var inTripleDoubleQuote = false
        var inTripleSingleQuote = false
        var inLineComment = false
        var inBlockComment = false
        var escaped = false

        var i = 0
        while (i < content.length) {
            val ch = content[i]
            val next = if (i + 1 < content.length) content[i + 1] else '\u0000'

            if (inLineComment) {
                if (ch == '\n') inLineComment = false
                i++
                continue
            }
            if (inBlockComment) {
                if (ch == '*' && next == '/') {
                    inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (inTripleDoubleQuote) {
                if (content.startsWith("\"\"\"", i)) {
                    inTripleDoubleQuote = false
                    i += 3
                } else {
                    i++
                }
                continue
            }
            if (inTripleSingleQuote) {
                if (content.startsWith("'''", i)) {
                    inTripleSingleQuote = false
                    i += 3
                } else {
                    i++
                }
                continue
            }
            if (inSingleQuote) {
                if (!escaped && ch == '\\') {
                    escaped = true
                } else if (!escaped && ch == '\'') {
                    inSingleQuote = false
                } else {
                    escaped = false
                }
                i++
                continue
            }
            if (inDoubleQuote) {
                if (!escaped && ch == '\\') {
                    escaped = true
                } else if (!escaped && ch == '"') {
                    inDoubleQuote = false
                } else {
                    escaped = false
                }
                i++
                continue
            }

            if (langLabel != "Python" && ch == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (langLabel != "Python" && ch == '/' && next == '*') {
                inBlockComment = true
                i += 2
                continue
            }
            if (langLabel == "Python" && ch == '#') {
                inLineComment = true
                i++
                continue
            }

            if (content.startsWith("\"\"\"", i)) {
                inTripleDoubleQuote = true
                i += 3
                continue
            }
            if (langLabel == "Python" && content.startsWith("'''", i)) {
                inTripleSingleQuote = true
                i += 3
                continue
            }

            when (ch) {
                '\'' -> inSingleQuote = true
                '"' -> inDoubleQuote = true
                '{', '(', '[' -> stack.addLast(ch)
                '}' -> if (stack.isEmpty() || stack.removeLast() != '{') {
                    errors += "Chave '}' sem correspondente em $langLabel."
                    return
                }
                ')' -> if (stack.isEmpty() || stack.removeLast() != '(') {
                    errors += "Parêntese ')' sem correspondente em $langLabel."
                    return
                }
                ']' -> if (stack.isEmpty() || stack.removeLast() != '[') {
                    errors += "Colchete ']' sem correspondente em $langLabel."
                    return
                }
            }
            i++
        }

        if (inDoubleQuote || inSingleQuote || inTripleDoubleQuote || inTripleSingleQuote) {
            errors += "String não fechada em $langLabel."
        }
        if (inBlockComment) {
            errors += "Comentário de bloco não fechado em $langLabel."
        }
        if (stack.isNotEmpty()) {
            errors += "Delimitadores não fechados em $langLabel: ${stack.joinToString(" ")}"
        }
    }
}
