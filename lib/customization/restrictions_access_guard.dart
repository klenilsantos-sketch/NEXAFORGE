import 'dart:convert';
import 'dart:math';
import 'package:crypto/crypto.dart';

class RestrictionsAccessLogEntry {
  final String attemptId;
  final String timestampIso;
  final String attemptedUsername;
  final String outcome;
  final String detail;

  const RestrictionsAccessLogEntry({
    required this.attemptId,
    required this.timestampIso,
    required this.attemptedUsername,
    required this.outcome,
    required this.detail,
  });
}

class RestrictionsAccessGuard {
  String? _configuredUsername;
  String? _saltHex;
  String? _passwordHashHex;
  String? _activeSessionToken;
  int _sessionExpiresAtMs = 0;
  final List<RestrictionsAccessLogEntry> _accessLog = [];

  bool get isAdminConfigured =>
      _configuredUsername != null && _passwordHashHex != null;
  String? get configuredUsername => _configuredUsername;
  bool get isSessionActive =>
      _activeSessionToken != null &&
      DateTime.now().millisecondsSinceEpoch < _sessionExpiresAtMs;
  List<RestrictionsAccessLogEntry> get accessLog =>
      List.unmodifiable(_accessLog);

  bool setupInitialAdmin(String username, String passcode) {
    final cleanUser = username.trim();
    if (cleanUser.length < 3 || passcode.length < 6) return false;
    final rng = Random.secure();
    final saltBytes = List<int>.generate(16, (_) => rng.nextInt(256));
    _saltHex = saltBytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
    _configuredUsername = cleanUser;
    _passwordHashHex = _deriveHash(passcode, _saltHex!);
    _issueSession(cleanUser);
    _recordLog(cleanUser, 'setup', 'Credencial administrativa configurada.');
    return true;
  }

  bool login(String username, String passcode) {
    final cleanUser = username.trim();
    if (!isAdminConfigured) {
      return setupInitialAdmin(cleanUser, passcode);
    }
    if (cleanUser != _configuredUsername) {
      _recordLog(cleanUser, 'denied', 'Usuário inválido.');
      return false;
    }
    final candidateHash = _deriveHash(passcode, _saltHex!);
    if (!_constantTimeEquals(candidateHash, _passwordHashHex!)) {
      _recordLog(cleanUser, 'denied', 'Senha incorreta.');
      return false;
    }
    _issueSession(cleanUser);
    _recordLog(cleanUser, 'granted', 'Sessão administrativa iniciada.');
    return true;
  }

  void logout() {
    final user = _configuredUsername ?? 'admin';
    _activeSessionToken = null;
    _sessionExpiresAtMs = 0;
    _recordLog(user, 'session_ended', 'Sessão encerrada manualmente.');
  }

  void _issueSession(String username) {
    final rng = Random.secure();
    final bytes = List<int>.generate(24, (_) => rng.nextInt(256));
    _activeSessionToken = base64UrlEncode(bytes);
    _sessionExpiresAtMs =
        DateTime.now().millisecondsSinceEpoch + const Duration(hours: 4).inMilliseconds;
  }

  String _deriveHash(String passcode, String saltHex) {
    // Stretched SHA-256 KDF (10,000 rounds) for local credential verification
    var digest = utf8.encode('$saltHex:$passcode');
    for (var i = 0; i < 10000; i++) {
      digest = sha256.convert(digest).bytes;
    }
    return digest.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
  }

  bool _constantTimeEquals(String a, String b) {
    if (a.length != b.length) return false;
    var diff = 0;
    for (var i = 0; i < a.length; i++) {
      diff |= a.codeUnitAt(i) ^ b.codeUnitAt(i);
    }
    return diff == 0;
  }

  void _recordLog(String user, String outcome, String detail) {
    _accessLog.insert(
      0,
      RestrictionsAccessLogEntry(
        attemptId: 'adm_${DateTime.now().millisecondsSinceEpoch}',
        timestampIso: DateTime.now().toIso8601String(),
        attemptedUsername: user,
        outcome: outcome,
        detail: detail,
      ),
    );
    if (_accessLog.length > 80) _accessLog.removeLast();
  }
}
