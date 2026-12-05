import 'dart:convert';
import 'dart:math' as math;

class PromptPreset {
  final String id;
  final String name;
  final String positive;
  final String negative;
  final String description;

  const PromptPreset({
    required this.id,
    required this.name,
    required this.positive,
    required this.negative,
    required this.description,
  });
}

class SavedPromptEntry {
  final String positive;
  final String negative;
  final int savedAtMillis;

  const SavedPromptEntry({
    required this.positive,
    required this.negative,
    required this.savedAtMillis,
  });
}

class PromptSelectionResolution {
  final int start;
  final int end;
  final String rawSpan;
  final String cleanText;
  final double currentWeight;

  const PromptSelectionResolution({
    required this.start,
    required this.end,
    required this.rawSpan,
    required this.cleanText,
    required this.currentWeight,
  });
}

class WeightedTokenSummary {
  final String text;
  final double weight;

  const WeightedTokenSummary({
    required this.text,
    required this.weight,
  });
}

class PromptSnapshot {
  final String positive;
  final String negative;

  const PromptSnapshot({
    required this.positive,
    required this.negative,
  });

  @override
  bool operator ==(Object other) =>
      other is PromptSnapshot &&
      other.positive == positive &&
      other.negative == negative;

  @override
  int get hashCode => Object.hash(positive, negative);
}

class PromptWeightEditor {
  static const double minWeight = 0.1;
  static const double maxWeight = 2.0;
  static const double defaultWeight = 1.0;
  static const double defaultStep = 0.1;

  static final RegExp _weightedGroupRegex =
      RegExp(r'\(([^():]+):([0-9]+(?:[.,][0-9]+)?)\)');
  static final RegExp _parenGroupRegex = RegExp(r'\(([^():]+)\)');
  static final RegExp _bracketGroupRegex = RegExp(r'\[([^\[\]:]+)\]');

  static const List<PromptPreset> builtinPresets = [
    PromptPreset(
      id: 'portrait_natural',
      name: 'Retrato natural',
      positive:
          'portrait, (detailed eyes:1.2), natural skin texture, (soft lighting:0.8)',
      negative: 'blurry, deformed hands, plastic skin, watermark',
      description: 'Equilibra nitidez ocular com iluminação suave.',
    ),
    PromptPreset(
      id: 'studio_product',
      name: 'Estúdio / Produto',
      positive:
          'clean studio photo, (sharp product edges:1.3), neutral backdrop, (soft shadow:0.7)',
      negative: 'cluttered background, harsh glare, low resolution',
      description: 'Destaca contornos de produto sem fundo poluído.',
    ),
    PromptPreset(
      id: 'cinematic_scene',
      name: 'Cinematográfico',
      positive:
          'wide angle scene, (dramatic atmosphere:1.2), realistic materials, film grain',
      negative: 'cartoon, oversaturated, text, logo',
      description: 'Reforça atmosfera mantendo proporções realistas.',
    ),
    PromptPreset(
      id: 'documentary_preserve',
      name: 'Documentário conservador',
      positive:
          'documentary photo, accurate textures, (natural colors:1.1), balanced exposure',
      negative: 'fantasy, surreal distortion, heavy retouching',
      description: 'Mantém fidelidade documental e cores neutras.',
    ),
  ];

  static double clampWeight(double weight) {
    final clamped = weight.clamp(minWeight, maxWeight);
    return (clamped * 10.0).roundToDouble() / 10.0;
  }

  static double stepWeight(double current, {double delta = defaultStep}) {
    return clampWeight(current + delta);
  }

  static String formatWeight(double weight) {
    return clampWeight(weight).toStringAsFixed(1);
  }

  static double? parseWeightInput(String raw) {
    final normalized = raw.trim().replaceAll(',', '.');
    if (normalized.isEmpty) return null;
    final parsed = double.tryParse(normalized);
    if (parsed == null || !parsed.isFinite) return null;
    return clampWeight(parsed);
  }

  static PromptSelectionResolution? resolveSelection(
    String prompt,
    int selectionStart,
    int selectionEnd,
  ) {
    if (prompt.trim().isEmpty) return null;
    final rawMin = math.min(selectionStart, selectionEnd).clamp(0, prompt.length);
    final rawMax = math.max(selectionStart, selectionEnd).clamp(0, prompt.length);

    final existing = _findEnclosingWrapper(prompt, rawMin, rawMax);
    if (existing != null &&
        (rawMin == rawMax ||
            (rawMin >= existing.$1 && rawMax <= existing.$2))) {
      final rawSpan = prompt.substring(existing.$1, existing.$2);
      final parsed = _unwrapSpan(rawSpan);
      if (parsed.$1.trim().isNotEmpty) {
        return PromptSelectionResolution(
          start: existing.$1,
          end: existing.$2,
          rawSpan: rawSpan,
          cleanText: parsed.$1,
          currentWeight: parsed.$2,
        );
      }
    }

    if (rawMax > rawMin) {
      var s = rawMin;
      var e = rawMax;
      while (s < e && (_isWhitespace(prompt[s]) || prompt[s] == ',')) {
        s++;
      }
      while (e > s && (_isWhitespace(prompt[e - 1]) || prompt[e - 1] == ',')) {
        e--;
      }
      if (s >= e) return null;
      final exactSpan = prompt.substring(s, e);
      final parsed = _unwrapSpan(exactSpan);
      if (parsed.$1.trim().isEmpty) return null;
      return PromptSelectionResolution(
        start: s,
        end: e,
        rawSpan: exactSpan,
        cleanText: parsed.$1,
        currentWeight: parsed.$2,
      );
    }

    final idx = math.min(rawMin, prompt.length - 1);
    final int pivot;
    if (_isWhitespace(prompt[idx]) || prompt[idx] == ',') {
      if (idx > 0 && !_isWhitespace(prompt[idx - 1]) && prompt[idx - 1] != ',') {
        pivot = idx - 1;
      } else {
        return null;
      }
    } else {
      pivot = idx;
    }

    var wordStart = pivot;
    while (wordStart > 0 && _isWordChar(prompt[wordStart - 1])) {
      wordStart--;
    }
    var wordEnd = pivot + 1;
    while (wordEnd < prompt.length && _isWordChar(prompt[wordEnd])) {
      wordEnd++;
    }
    if (wordStart >= wordEnd) return null;
    final word = prompt.substring(wordStart, wordEnd).trim();
    if (word.isEmpty) return null;

    return PromptSelectionResolution(
      start: wordStart,
      end: wordEnd,
      rawSpan: word,
      cleanText: word,
      currentWeight: defaultWeight,
    );
  }

  static List<PromptSelectionResolution> listCommaSegments(String prompt) {
    if (prompt.trim().isEmpty) return const [];
    final result = <PromptSelectionResolution>[];
    var cursor = 0;
    while (cursor < prompt.length) {
      final comma = prompt.indexOf(',', cursor);
      final segmentEnd = comma == -1 ? prompt.length : comma;
      var s = cursor;
      var e = segmentEnd;
      while (s < e && _isWhitespace(prompt[s])) {
        s++;
      }
      while (e > s && _isWhitespace(prompt[e - 1])) {
        e--;
      }
      if (s < e) {
        final raw = prompt.substring(s, e);
        final parsed = _unwrapSpan(raw);
        if (parsed.$1.trim().isNotEmpty) {
          result.add(PromptSelectionResolution(
            start: s,
            end: e,
            rawSpan: raw,
            cleanText: parsed.$1,
            currentWeight: parsed.$2,
          ));
        }
      }
      cursor = segmentEnd + 1;
    }
    return result;
  }

  static String applyWeightToSelection(
    String prompt,
    PromptSelectionResolution selection,
    double newWeight,
  ) {
    if (selection.start < 0 ||
        selection.end > prompt.length ||
        selection.start > selection.end) {
      throw ArgumentError('Offsets inválidos para atualização de peso no prompt.');
    }
    final clean = selection.cleanText.trim();
    if (clean.isEmpty) {
      throw ArgumentError('O trecho selecionado não pode ficar vazio.');
    }
    final clamped = clampWeight(newWeight);
    final replacement = (clamped - defaultWeight).abs() < 0.05
        ? clean
        : '($clean:${formatWeight(clamped)})';
    return prompt.substring(0, selection.start) +
        replacement +
        prompt.substring(selection.end);
  }

  static List<WeightedTokenSummary> extractWeightedSegments(String prompt) {
    if (prompt.trim().isEmpty) return const [];
    return listCommaSegments(prompt)
        .where((s) => (s.currentWeight - defaultWeight).abs() >= 0.05)
        .map((s) => WeightedTokenSummary(text: s.cleanText, weight: s.currentWeight))
        .toList();
  }

  static String formatWeightsSummary(String prompt) {
    final weighted = extractWeightedSegments(prompt);
    if (weighted.isEmpty) return 'Padrão (1.0)';
    return weighted
        .map((w) => '${w.text}:${formatWeight(w.weight)}')
        .join(', ');
  }

  static String encodeHistoryJson(List<SavedPromptEntry> entries) {
    return jsonEncode(
      entries.take(15).map((e) => {
            'positive': e.positive,
            'negative': e.negative,
            'savedAtMillis': e.savedAtMillis,
          }).toList(),
    );
  }

  static List<SavedPromptEntry> decodeHistoryJson(String json) {
    if (json.trim().isEmpty) return const [];
    try {
      final decoded = jsonDecode(json) as List<dynamic>;
      return decoded
          .whereType<Map<String, dynamic>>()
          .map((obj) => SavedPromptEntry(
                positive: obj['positive'] as String? ?? '',
                negative: obj['negative'] as String? ?? '',
                savedAtMillis: (obj['savedAtMillis'] as num?)?.toInt() ?? 0,
              ))
          .where((e) =>
              e.positive.trim().isNotEmpty || e.negative.trim().isNotEmpty)
          .toList();
    } catch (_) {
      return const [];
    }
  }

  static (String, double) _unwrapSpan(String span) {
    final trimmed = span.trim();
    final wMatch = _weightedGroupRegex.firstMatch(trimmed);
    if (wMatch != null && wMatch.group(0) == trimmed) {
      final inner = wMatch.group(1)!.trim();
      final w = parseWeightInput(wMatch.group(2)!) ?? defaultWeight;
      return (inner, w);
    }
    final pMatch = _parenGroupRegex.firstMatch(trimmed);
    if (pMatch != null && pMatch.group(0) == trimmed) {
      return (pMatch.group(1)!.trim(), 1.1);
    }
    final bMatch = _bracketGroupRegex.firstMatch(trimmed);
    if (bMatch != null && bMatch.group(0) == trimmed) {
      return (bMatch.group(1)!.trim(), 0.9);
    }
    return (trimmed, defaultWeight);
  }

  static (int, int)? _findEnclosingWrapper(String prompt, int start, int end) {
    for (final regex in [
      _weightedGroupRegex,
      _parenGroupRegex,
      _bracketGroupRegex,
    ]) {
      for (final m in regex.allMatches(prompt)) {
        if (start >= m.start && end <= m.end) {
          return (m.start, m.end);
        }
      }
    }
    return null;
  }

  static bool _isWhitespace(String ch) => ch.trim().isEmpty;

  static bool _isWordChar(String ch) =>
      ch != ',' &&
      !_isWhitespace(ch) &&
      ch != '(' &&
      ch != ')' &&
      ch != '[' &&
      ch != ']';
}

class PromptUndoRedoStack {
  final int maxEntries;
  final List<PromptSnapshot> _history = [];
  int _cursor = -1;

  PromptUndoRedoStack({this.maxEntries = 40});

  bool get canUndo => _cursor > 0;
  bool get canRedo => _cursor >= 0 && _cursor < _history.length - 1;

  void reset(PromptSnapshot initial) {
    _history
      ..clear()
      ..add(initial);
    _cursor = 0;
  }

  void record(PromptSnapshot snapshot) {
    if (_cursor >= 0 &&
        _cursor < _history.length &&
        _history[_cursor] == snapshot) {
      return;
    }
    while (_history.length - 1 > _cursor) {
      _history.removeLast();
    }
    _history.add(snapshot);
    while (_history.length > maxEntries) {
      _history.removeAt(0);
    }
    _cursor = _history.length - 1;
  }

  PromptSnapshot? undo() {
    if (!canUndo) return null;
    _cursor--;
    return _history[_cursor];
  }

  PromptSnapshot? redo() {
    if (!canRedo) return null;
    _cursor++;
    return _history[_cursor];
  }
}
