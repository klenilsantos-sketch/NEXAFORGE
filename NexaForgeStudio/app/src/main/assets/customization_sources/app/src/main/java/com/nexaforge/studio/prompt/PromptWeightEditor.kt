package com.nexaforge.studio.prompt

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class PromptPreset(
    val id: String,
    val name: String,
    val positive: String,
    val negative: String,
    val description: String
)

data class SavedPromptEntry(
    val positive: String,
    val negative: String,
    val savedAtMillis: Long
)

data class PromptSelectionResolution(
    val start: Int,
    val end: Int,
    val rawSpan: String,
    val cleanText: String,
    val currentWeight: Float
)

data class WeightedTokenSummary(
    val text: String,
    val weight: Float
)

data class PromptSnapshot(
    val positive: String,
    val negative: String
)

/**
 * Editor e serializador puro de pesos por palavra/trecho no prompt, compatível com `PromptProcessor.hpp`
 * (agrupamentos `(texto:peso)` e `[texto]`).
 *
 * Aviso conceitual (Manual 2 Seção 12): estes pesos controlam atenção/condicionamento na leitura do prompt,
 * nunca alterando pesos treináveis internos do modelo SD 1.5.
 */
object PromptWeightEditor {

    const val MIN_WEIGHT = 0.1f
    const val MAX_WEIGHT = 2.0f
    const val DEFAULT_WEIGHT = 1.0f
    const val DEFAULT_STEP = 0.1f

    @Volatile
    var nativePromptParser: ((String) -> String)? = null

    private val WEIGHTED_GROUP_REGEX = Regex("""\(([^():]+):([0-9]+(?:[.,][0-9]+)?)\)""")
    private val PAREN_GROUP_REGEX = Regex("""\(([^():]+)\)""")
    private val BRACKET_GROUP_REGEX = Regex("""\[([^\[\]:]+)\]""")

    val BUILTIN_PRESETS: List<PromptPreset> = listOf(
        PromptPreset(
            id = "portrait_natural",
            name = "Retrato natural",
            positive = "portrait, (detailed eyes:1.2), natural skin texture, (soft lighting:0.8)",
            negative = "blurry, deformed hands, plastic skin, watermark",
            description = "Equilibra nitidez ocular com iluminação suave."
        ),
        PromptPreset(
            id = "studio_product",
            name = "Estúdio / Produto",
            positive = "clean studio photo, (sharp product edges:1.3), neutral backdrop, (soft shadow:0.7)",
            negative = "cluttered background, harsh glare, low resolution",
            description = "Destaca contornos de produto sem fundo poluído."
        ),
        PromptPreset(
            id = "cinematic_scene",
            name = "Cinematográfico",
            positive = "wide angle scene, (dramatic atmosphere:1.2), realistic materials, film grain",
            negative = "cartoon, oversaturated, text, logo",
            description = "Reforça atmosfera mantendo proporções realistas."
        ),
        PromptPreset(
            id = "documentary_preserve",
            name = "Documentário conservador",
            positive = "documentary photo, accurate textures, (natural colors:1.1), balanced exposure",
            negative = "fantasy, surreal distortion, heavy retouching",
            description = "Mantém fidelidade documental e cores neutras."
        )
    )

    fun clampWeight(weight: Float): Float {
        val clamped = weight.coerceIn(MIN_WEIGHT, MAX_WEIGHT)
        return (clamped * 10f).roundToInt() / 10f
    }

    fun stepWeight(current: Float, delta: Float = DEFAULT_STEP): Float {
        return clampWeight(current + delta)
    }

    fun formatWeight(weight: Float): String {
        return String.format(Locale.US, "%.1f", clampWeight(weight))
    }

    fun parseWeightInput(raw: String): Float? {
        val normalized = raw.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        val parsed = normalized.toFloatOrNull() ?: return null
        if (!parsed.isFinite()) return null
        return clampWeight(parsed)
    }

    /**
     * Resolve uma seleção explícita `(selectionStart..selectionEnd)` ou um toque de cursor
     * `(selectionStart == selectionEnd)` para o trecho/grupo `(trecho:peso)` correspondente.
     */
    fun resolveSelection(
        prompt: String,
        selectionStart: Int,
        selectionEnd: Int
    ): PromptSelectionResolution? {
        if (prompt.isBlank()) return null
        val rawMin = minOf(selectionStart, selectionEnd).coerceIn(0, prompt.length)
        val rawMax = maxOf(selectionStart, selectionEnd).coerceIn(0, prompt.length)

        // 1. Primeiro verifica se o cursor/seleção cai dentro de um grupo existente (...:w), (...) ou [...]
        val existingWrapper = findEnclosingWrapper(prompt, rawMin, rawMax)
        if (existingWrapper != null && (rawMin == rawMax || (rawMin >= existingWrapper.first && rawMax <= existingWrapper.second))) {
            val rawSpan = prompt.substring(existingWrapper.first, existingWrapper.second)
            val parsed = unwrapSpan(rawSpan)
            if (parsed.first.isNotBlank()) {
                return PromptSelectionResolution(
                    start = existingWrapper.first,
                    end = existingWrapper.second,
                    rawSpan = rawSpan,
                    cleanText = parsed.first,
                    currentWeight = parsed.second
                )
            }
        }

        // 2. Se houver seleção não vazia, limpa espaços/vírgulas externas sem perder offsets reais
        if (rawMax > rawMin) {
            var s = rawMin
            var e = rawMax
            while (s < e && (prompt[s].isWhitespace() || prompt[s] == ',')) s++
            while (e > s && (prompt[e - 1].isWhitespace() || prompt[e - 1] == ',')) e--
            if (s >= e) return null

            val exactSpan = prompt.substring(s, e)
            val parsed = unwrapSpan(exactSpan)
            if (parsed.first.isBlank()) return null
            return PromptSelectionResolution(
                start = s,
                end = e,
                rawSpan = exactSpan,
                cleanText = parsed.first,
                currentWeight = parsed.second
            )
        }

        // 3. Cursor único (toque em uma palavra): expande até delimitadores (vírgula ou parênteses/espaço)
        val idx = rawMin.coerceAtMost(prompt.lastIndex)
        val pivot = if (prompt[idx].isWhitespace() || prompt[idx] == ',') {
            if (idx > 0 && !prompt[idx - 1].isWhitespace() && prompt[idx - 1] != ',') idx - 1 else return null
        } else {
            idx
        }

        var wordStart = pivot
        while (wordStart > 0 && isWordChar(prompt[wordStart - 1])) {
            wordStart--
        }
        var wordEnd = pivot + 1
        while (wordEnd < prompt.length && isWordChar(prompt[wordEnd])) {
            wordEnd++
        }
        if (wordStart >= wordEnd) return null
        val word = prompt.substring(wordStart, wordEnd).trim()
        if (word.isEmpty()) return null

        return PromptSelectionResolution(
            start = wordStart,
            end = wordEnd,
            rawSpan = word,
            cleanText = word,
            currentWeight = DEFAULT_WEIGHT
        )
    }

    /**
     * Lista segmentos separados por vírgula com seus offsets exatos no prompt para seleção rápida por toque.
     */
    fun listCommaSegments(prompt: String): List<PromptSelectionResolution> {
        if (prompt.isBlank()) return emptyList()
        val result = mutableListOf<PromptSelectionResolution>()
        var cursor = 0
        while (cursor < prompt.length) {
            val comma = prompt.indexOf(',', cursor)
            val segmentEnd = if (comma == -1) prompt.length else comma
            var s = cursor
            var e = segmentEnd
            while (s < e && prompt[s].isWhitespace()) s++
            while (e > s && prompt[e - 1].isWhitespace()) e--
            if (s < e) {
                val raw = prompt.substring(s, e)
                val (clean, w) = unwrapSpan(raw)
                if (clean.isNotBlank()) {
                    result += PromptSelectionResolution(
                        start = s,
                        end = e,
                        rawSpan = raw,
                        cleanText = clean,
                        currentWeight = w
                    )
                }
            }
            cursor = segmentEnd + 1
        }
        return result
    }

    /**
     * Atualiza SOMENTE o trecho selecionado com a sintaxe `(trecho:peso)` quando `weight != 1.0`,
     * ou remove o agrupamento quando `weight == 1.0` (neutro).
     */
    fun applyWeightToSelection(
        prompt: String,
        selection: PromptSelectionResolution,
        newWeight: Float
    ): String {
        require(selection.start in 0..prompt.length && selection.end in selection.start..prompt.length) {
            "Offsets inválidos para atualização de peso no prompt."
        }
        val clean = selection.cleanText.trim()
        require(clean.isNotEmpty()) { "O trecho selecionado não pode ficar vazio." }

        val clamped = clampWeight(newWeight)
        val replacement = if (abs(clamped - DEFAULT_WEIGHT) < 0.05f) {
            clean
        } else {
            "($clean:${formatWeight(clamped)})"
        }

        return buildString(prompt.length + 12) {
            append(prompt, 0, selection.start)
            append(replacement)
            append(prompt, selection.end, prompt.length)
        }
    }

    fun extractWeightedSegments(prompt: String): List<WeightedTokenSummary> {
        if (prompt.isBlank()) return emptyList()
        val segments = listCommaSegments(prompt)
        return segments
            .filter { abs(it.currentWeight - DEFAULT_WEIGHT) >= 0.05f }
            .map { WeightedTokenSummary(text = it.cleanText, weight = it.currentWeight) }
    }

    fun extractWeightedSegmentsNativeAware(prompt: String): List<WeightedTokenSummary> {
        if (prompt.isBlank()) return emptyList()
        val nativeRaw = runCatching { nativePromptParser?.invoke(prompt) }.getOrNull()
        if (!nativeRaw.isNullOrBlank()) {
            val parsed = nativeRaw.lineSequence()
                .mapNotNull { line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) return@mapNotNull null
                    val sep = trimmed.lastIndexOf('|')
                    if (sep <= 0 || sep >= trimmed.lastIndex) return@mapNotNull null
                    val token = trimmed.substring(0, sep).trim()
                    val weight = trimmed.substring(sep + 1).trim().toFloatOrNull() ?: return@mapNotNull null
                    if (token.isEmpty() || !weight.isFinite()) return@mapNotNull null
                    WeightedTokenSummary(text = token, weight = clampWeight(weight))
                }
                .filter { abs(it.weight - DEFAULT_WEIGHT) >= 0.05f }
                .toList()
            if (parsed.isNotEmpty()) {
                return parsed
            }
        }
        return extractWeightedSegments(prompt)
    }

    fun formatWeightsSummary(prompt: String): String {
        val weighted = extractWeightedSegments(prompt)
        if (weighted.isEmpty()) return "Padrão (1.0)"
        return weighted.joinToString(", ") { "${it.text}:${formatWeight(it.weight)}" }
    }

    fun encodeHistoryJson(entries: List<SavedPromptEntry>): String {
        val arr = JSONArray()
        entries.take(15).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("positive", item.positive)
                    put("negative", item.negative)
                    put("savedAtMillis", item.savedAtMillis)
                }
            )
        }
        return arr.toString()
    }

    fun decodeHistoryJson(json: String): List<SavedPromptEntry> {
        if (json.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pos = obj.optString("positive")
                val neg = obj.optString("negative")
                if (pos.isNotBlank() || neg.isNotBlank()) {
                    add(
                        SavedPromptEntry(
                            positive = pos,
                            negative = neg,
                            savedAtMillis = obj.optLong("savedAtMillis", 0L)
                        )
                    )
                }
            }
        }
    }

    private fun unwrapSpan(span: String): Pair<String, Float> {
        val trimmed = span.trim()
        WEIGHTED_GROUP_REGEX.matchEntire(trimmed)?.let { match ->
            val inner = match.groupValues[1].trim()
            val w = parseWeightInput(match.groupValues[2]) ?: DEFAULT_WEIGHT
            return inner to w
        }
        PAREN_GROUP_REGEX.matchEntire(trimmed)?.let { match ->
            return match.groupValues[1].trim() to 1.1f
        }
        BRACKET_GROUP_REGEX.matchEntire(trimmed)?.let { match ->
            return match.groupValues[1].trim() to 0.9f
        }
        return trimmed to DEFAULT_WEIGHT
    }

    private fun findEnclosingWrapper(prompt: String, start: Int, end: Int): Pair<Int, Int>? {
        val candidateRegexes = listOf(WEIGHTED_GROUP_REGEX, PAREN_GROUP_REGEX, BRACKET_GROUP_REGEX)
        for (regex in candidateRegexes) {
            for (match in regex.findAll(prompt)) {
                val s = match.range.first
                val e = match.range.last + 1
                if (start >= s && end <= e) {
                    return s to e
                }
            }
        }
        return null
    }

    private fun isWordChar(ch: Char): Boolean {
        return ch != ',' && !ch.isWhitespace() && ch != '(' && ch != ')' && ch != '[' && ch != ']'
    }
}

class PromptUndoRedoStack(maxEntries: Int = 40) {
    private val limit = maxEntries.coerceAtLeast(2)
    private val history = ArrayDeque<PromptSnapshot>()
    private var cursor = -1

    val canUndo: Boolean
        get() = cursor > 0

    val canRedo: Boolean
        get() = cursor in 0 until history.lastIndex

    fun reset(initial: PromptSnapshot) {
        history.clear()
        history.addLast(initial)
        cursor = 0
    }

    fun record(snapshot: PromptSnapshot) {
        if (cursor in 0..history.lastIndex && history[cursor] == snapshot) return
        while (history.lastIndex > cursor) {
            history.removeLast()
        }
        history.addLast(snapshot)
        while (history.size > limit) {
            history.removeFirst()
        }
        cursor = history.lastIndex
    }

    fun undo(): PromptSnapshot? {
        if (!canUndo) return null
        cursor--
        return history[cursor]
    }

    fun redo(): PromptSnapshot? {
        if (!canRedo) return null
        cursor++
        return history[cursor]
    }
}
