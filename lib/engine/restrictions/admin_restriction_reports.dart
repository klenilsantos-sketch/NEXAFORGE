import 'dart:convert';
import 'dart:io';
import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';

class AdminModuleFailureDetail {
  final String moduleId;
  final String moduleName;
  final String checkId;
  final String checkTitle;
  final String errorMessage;
  final String stackTraceSnippet;

  const AdminModuleFailureDetail({
    required this.moduleId,
    required this.moduleName,
    required this.checkId,
    required this.checkTitle,
    required this.errorMessage,
    this.stackTraceSnippet = '',
  });

  Map<String, dynamic> toJson() => {
        'moduleId': moduleId,
        'moduleName': moduleName,
        'checkId': checkId,
        'checkTitle': checkTitle,
        'errorMessage': errorMessage,
        'stackTraceSnippet': stackTraceSnippet,
      };

  factory AdminModuleFailureDetail.fromJson(Map<String, dynamic> json) =>
      AdminModuleFailureDetail(
        moduleId: json['moduleId'] as String? ?? '',
        moduleName: json['moduleName'] as String? ?? '',
        checkId: json['checkId'] as String? ?? '',
        checkTitle: json['checkTitle'] as String? ?? '',
        errorMessage: json['errorMessage'] as String? ?? '',
        stackTraceSnippet: json['stackTraceSnippet'] as String? ?? '',
      );
}

class AdminRestrictionReport {
  final String reportId;
  final int createdAtMillis;
  final List<String> failedModules;
  final List<AdminModuleFailureDetail> moduleFailures;
  final String generationMode;
  final String modelId;
  final String projectId;
  final String stage;
  final bool isSecondAiPass;
  final bool generationSucceeded;
  final String? outputImagePath;
  final String? generationErrorMessage;
  final String summaryText;
  final bool resolved;
  final int? resolvedAtMillis;
  final String? resolvedNote;

  const AdminRestrictionReport({
    required this.reportId,
    required this.createdAtMillis,
    required this.failedModules,
    required this.moduleFailures,
    required this.generationMode,
    required this.modelId,
    required this.projectId,
    required this.stage,
    required this.isSecondAiPass,
    required this.generationSucceeded,
    this.outputImagePath,
    this.generationErrorMessage,
    required this.summaryText,
    this.resolved = false,
    this.resolvedAtMillis,
    this.resolvedNote,
  });

  AdminRestrictionReport copyWith({
    String? reportId,
    bool? resolved,
    int? resolvedAtMillis,
    String? resolvedNote,
  }) {
    return AdminRestrictionReport(
      reportId: reportId ?? this.reportId,
      createdAtMillis: createdAtMillis,
      failedModules: failedModules,
      moduleFailures: moduleFailures,
      generationMode: generationMode,
      modelId: modelId,
      projectId: projectId,
      stage: stage,
      isSecondAiPass: isSecondAiPass,
      generationSucceeded: generationSucceeded,
      outputImagePath: outputImagePath,
      generationErrorMessage: generationErrorMessage,
      summaryText: summaryText,
      resolved: resolved ?? this.resolved,
      resolvedAtMillis: resolvedAtMillis ?? this.resolvedAtMillis,
      resolvedNote: resolvedNote ?? this.resolvedNote,
    );
  }

  Map<String, dynamic> toJson() => {
        'reportId': reportId,
        'createdAtMillis': createdAtMillis,
        'failedModules': failedModules,
        'moduleFailures': moduleFailures.map((e) => e.toJson()).toList(),
        'generationMode': generationMode,
        'modelId': modelId,
        'projectId': projectId,
        'stage': stage,
        'isSecondAiPass': isSecondAiPass,
        'generationSucceeded': generationSucceeded,
        if (outputImagePath != null) 'outputImagePath': outputImagePath,
        if (generationErrorMessage != null)
          'generationErrorMessage': generationErrorMessage,
        'summaryText': summaryText,
        'resolved': resolved,
        if (resolvedAtMillis != null) 'resolvedAtMillis': resolvedAtMillis,
        if (resolvedNote != null) 'resolvedNote': resolvedNote,
      };

  factory AdminRestrictionReport.fromJson(Map<String, dynamic> json) =>
      AdminRestrictionReport(
        reportId: json['reportId'] as String? ?? '',
        createdAtMillis: (json['createdAtMillis'] as num?)?.toInt() ?? 0,
        failedModules:
            ((json['failedModules'] as List<dynamic>?) ?? const [])
                .map((e) => e.toString())
                .toList(),
        moduleFailures:
            ((json['moduleFailures'] as List<dynamic>?) ?? const [])
                .map((e) => AdminModuleFailureDetail.fromJson(
                    e as Map<String, dynamic>))
                .toList(),
        generationMode: json['generationMode'] as String? ?? '',
        modelId: json['modelId'] as String? ?? '',
        projectId: json['projectId'] as String? ?? '',
        stage: json['stage'] as String? ?? '',
        isSecondAiPass: json['isSecondAiPass'] as bool? ?? false,
        generationSucceeded: json['generationSucceeded'] as bool? ?? false,
        outputImagePath: json['outputImagePath'] as String?,
        generationErrorMessage: json['generationErrorMessage'] as String?,
        summaryText: json['summaryText'] as String? ?? '',
        resolved: json['resolved'] as bool? ?? false,
        resolvedAtMillis: (json['resolvedAtMillis'] as num?)?.toInt(),
        resolvedNote: json['resolvedNote'] as String?,
      );
}

class AdminRestrictionReportsRepository extends ChangeNotifier {
  static const int maxReports = 200;
  final File? reportsFile;
  final Uuid _uuid = const Uuid();
  List<AdminRestrictionReport> _reports = [];

  AdminRestrictionReportsRepository({this.reportsFile}) {
    reloadFromDisk();
  }

  List<AdminRestrictionReport> get reports => List.unmodifiable(_reports);

  List<AdminRestrictionReport> reloadFromDisk() {
    final file = reportsFile;
    if (file == null || !file.existsSync()) return _reports;
    try {
      final list = jsonDecode(file.readAsStringSync()) as List<dynamic>;
      _reports = list
          .whereType<Map<String, dynamic>>()
          .map(AdminRestrictionReport.fromJson)
          .toList()
        ..sort((a, b) => b.createdAtMillis.compareTo(a.createdAtMillis));
      if (_reports.length > maxReports) {
        _reports = _reports.sublist(0, maxReports);
      }
      notifyListeners();
    } catch (_) {
      // ignore corrupt file
    }
    return _reports;
  }

  AdminRestrictionReport recordReport(AdminRestrictionReport report) {
    final normalized = report.reportId.trim().isEmpty
        ? report.copyWith(
            reportId:
                'adm_rep_${DateTime.now().millisecondsSinceEpoch}_${_uuid.v4().substring(0, 6)}',
          )
        : report;
    _reports = [normalized, ..._reports].take(maxReports).toList();
    _persistToDisk();
    notifyListeners();
    return normalized;
  }

  bool markResolved(String reportId, {String? note}) {
    var found = false;
    final now = DateTime.now().millisecondsSinceEpoch;
    _reports = _reports.map((item) {
      if (item.reportId == reportId) {
        found = true;
        return item.copyWith(
          resolved: true,
          resolvedAtMillis: now,
          resolvedNote: (note != null && note.trim().isNotEmpty)
              ? note.trim()
              : 'Marcado como corrigido pelo administrador.',
        );
      }
      return item;
    }).toList();
    if (found) {
      _persistToDisk();
      notifyListeners();
    }
    return found;
  }

  bool deleteReport(String reportId) {
    final before = _reports.length;
    _reports = _reports.where((e) => e.reportId != reportId).toList();
    if (_reports.length == before) return false;
    _persistToDisk();
    notifyListeners();
    return true;
  }

  int clearResolvedReports() {
    final remaining = _reports.where((e) => !e.resolved).toList();
    final removed = _reports.length - remaining.length;
    if (removed > 0) {
      _reports = remaining;
      _persistToDisk();
      notifyListeners();
    }
    return removed;
  }

  void _persistToDisk() {
    final file = reportsFile;
    if (file == null) return;
    try {
      file.parent.createSync(recursive: true);
      file.writeAsStringSync(
        const JsonEncoder.withIndent('  ')
            .convert(_reports.map((e) => e.toJson()).toList()),
      );
    } catch (_) {
      // best effort persistence
    }
  }
}
