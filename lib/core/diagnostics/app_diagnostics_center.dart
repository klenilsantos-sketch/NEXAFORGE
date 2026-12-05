import 'package:flutter/foundation.dart';

enum DiagnosticSeverity { info, warning, error, ruleBlock }

class DiagnosticEntry {
  final String id;
  final DiagnosticSeverity severity;
  final String title;
  final String whereHappened;
  final String moment;
  final String whatCaused;
  final String triggeringCall;
  final String? ruleId;
  final String? whyOverride;
  final int createdAtMillis;

  const DiagnosticEntry({
    required this.id,
    required this.severity,
    required this.title,
    required this.whereHappened,
    required this.moment,
    required this.whatCaused,
    required this.triggeringCall,
    this.ruleId,
    this.whyOverride,
    required this.createdAtMillis,
  });
}

class AppDiagnosticsCenter extends ChangeNotifier {
  static final AppDiagnosticsCenter instance = AppDiagnosticsCenter._();
  AppDiagnosticsCenter._();

  final List<DiagnosticEntry> _entries = [];
  DiagnosticEntry? _activePopupEntry;

  List<DiagnosticEntry> get entries => List.unmodifiable(_entries);
  DiagnosticEntry? get activePopupEntry => _activePopupEntry;

  void reportError({
    required String title,
    required String whereHappened,
    required String moment,
    required String whatCaused,
    required String triggeringCall,
    String? whyOverride,
    DiagnosticSeverity severity = DiagnosticSeverity.error,
    bool showPopup = true,
  }) {
    final entry = DiagnosticEntry(
      id: 'diag_${DateTime.now().millisecondsSinceEpoch}_${_entries.length}',
      severity: severity,
      title: title,
      whereHappened: whereHappened,
      moment: moment,
      whatCaused: whatCaused,
      triggeringCall: triggeringCall,
      whyOverride: whyOverride,
      createdAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
    _entries.insert(0, entry);
    if (_entries.length > 100) _entries.removeLast();
    if (showPopup) {
      _activePopupEntry = entry;
    }
    notifyListeners();
  }

  void reportRuleBlock({
    required String title,
    required String whereHappened,
    required String moment,
    required String blockingReason,
    required String triggeringCall,
    String? ruleId,
    bool showPopup = true,
  }) {
    final entry = DiagnosticEntry(
      id: 'rule_${DateTime.now().millisecondsSinceEpoch}_${_entries.length}',
      severity: DiagnosticSeverity.ruleBlock,
      title: title,
      whereHappened: whereHappened,
      moment: moment,
      whatCaused: blockingReason,
      triggeringCall: triggeringCall,
      ruleId: ruleId,
      createdAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
    _entries.insert(0, entry);
    if (_entries.length > 100) _entries.removeLast();
    if (showPopup) {
      _activePopupEntry = entry;
    }
    notifyListeners();
  }

  void dismissPopup() {
    _activePopupEntry = null;
    notifyListeners();
  }

  void openHistoryDialog() {
    if (_entries.isNotEmpty) {
      _activePopupEntry = _entries.first;
      notifyListeners();
    }
  }

  void clear() {
    _entries.clear();
    _activePopupEntry = null;
    notifyListeners();
  }
}
