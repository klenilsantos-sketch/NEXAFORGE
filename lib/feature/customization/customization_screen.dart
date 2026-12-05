import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../engine/core/motor_central_geracao_edicao.dart';
import '../../engine/restrictions/generation_restrictions_engine.dart';

class CustomizationScreen extends StatefulWidget {
  final StudioStateController controller;

  const CustomizationScreen({
    super.key,
    required this.controller,
  });

  @override
  State<CustomizationScreen> createState() => _CustomizationScreenState();
}

class _CustomizationScreenState extends State<CustomizationScreen> {
  final _userCtrl = TextEditingController(text: 'admin');
  final _passCtrl = TextEditingController();
  final _newRuleTitleCtrl = TextEditingController();
  final _newRuleDescCtrl = TextEditingController();
  final _newRuleTermsCtrl = TextEditingController();
  RuleScope _newRuleScope = RuleScope.prompt;

  @override
  void dispose() {
    _userCtrl.dispose();
    _passCtrl.dispose();
    _newRuleTitleCtrl.dispose();
    _newRuleDescCtrl.dispose();
    _newRuleTermsCtrl.dispose();
    super.dispose();
  }

  void _showEditRuleDialog(EditableRestrictionRule rule) {
    var enabled = rule.enabled;
    final termsCtrl =
        TextEditingController(text: rule.blockedTerms.join(', '));
    final limitCtrl = TextEditingController(
      text: rule.maxNumericLimit?.toString() ?? '',
    );

    showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setDialogState) => AlertDialog(
          title: Text('Editar: ${rule.title}'),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Regra ativa'),
                  value: enabled,
                  onChanged: (v) => setDialogState(() => enabled = v),
                ),
                TextField(
                  controller: termsCtrl,
                  maxLines: 3,
                  decoration: const InputDecoration(
                    labelText: 'Termos bloqueados (separados por vírgula)',
                    border: OutlineInputBorder(),
                  ),
                ),
                if (rule.maxNumericLimit != null) ...[
                  const SizedBox(height: 10),
                  TextField(
                    controller: limitCtrl,
                    keyboardType: TextInputType.number,
                    decoration: const InputDecoration(
                      labelText: 'Limite numérico máximo',
                      border: OutlineInputBorder(),
                    ),
                  ),
                ],
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(ctx).pop(),
              child: const Text('Cancelar'),
            ),
            FilledButton(
              onPressed: () {
                final terms = termsCtrl.text
                    .split(',')
                    .map((e) => e.trim())
                    .where((e) => e.isNotEmpty)
                    .toList();
                final numLimit = double.tryParse(limitCtrl.text.trim());
                final res = widget.controller.motorCentral.updateEditableRule(
                  profileId: widget.controller.motorCentral.activeProfileId,
                  ruleId: rule.id,
                  enabled: enabled,
                  blockedTerms: terms,
                  maxNumericLimit: numLimit ?? rule.maxNumericLimit,
                  author: widget.controller.accessGuard.configuredUsername ??
                      'admin_local',
                );
                Navigator.of(ctx).pop();
                ScaffoldMessenger.of(context).showSnackBar(
                  SnackBar(content: Text(res.message)),
                );
              },
              child: const Text('Salvar'),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final guard = widget.controller.accessGuard;
    final motor = widget.controller.motorCentral;
    final reportsRepo = motor.adminReportsRepository;

    if (!guard.isSessionActive) {
      return ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    guard.isAdminConfigured
                        ? 'Acesso Restrito · Login Administrativo'
                        : 'Configurar Senha Administrativa Local',
                    style: Theme.of(context)
                        .textTheme
                        .titleMedium
                        ?.copyWith(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 8),
                  const Text(
                    'Os Módulos 1 (Geração), 2 (Máscaras) e o Motor Central exigem autenticação local (SHA-256 KDF) para edição de regras.',
                  ),
                  const SizedBox(height: 12),
                  TextField(
                    controller: _userCtrl,
                    decoration: const InputDecoration(
                      labelText: 'Usuário administrador (mín. 3 caracteres)',
                      border: OutlineInputBorder(),
                    ),
                  ),
                  const SizedBox(height: 10),
                  TextField(
                    controller: _passCtrl,
                    obscureText: true,
                    decoration: const InputDecoration(
                      labelText: 'Senha local (mín. 6 caracteres)',
                      border: OutlineInputBorder(),
                    ),
                  ),
                  const SizedBox(height: 14),
                  SizedBox(
                    width: double.infinity,
                    child: FilledButton.icon(
                      onPressed: () {
                        final ok = guard.login(_userCtrl.text, _passCtrl.text);
                        setState(() {});
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text(
                              ok
                                  ? 'Sessão administrativa liberada.'
                                  : 'Credenciais inválidas (usuário >= 3, senha >= 6).',
                            ),
                          ),
                        );
                      },
                      icon: const Icon(Icons.lock_open),
                      label: Text(
                        guard.isAdminConfigured
                            ? 'Desbloquear Central'
                            : 'Configurar e Entrar',
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
      );
    }

    return AnimatedBuilder(
      animation: Listenable.merge([motor, reportsRepo]),
      builder: (context, _) {
        final activeProfile = motor.activeProfileState;
        return ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Card(
              child: ListTile(
                leading: const Icon(Icons.verified_user),
                title: Text(
                  'Sessão Admin: ${guard.configuredUsername ?? "admin"}',
                ),
                subtitle: Text(
                  'Perfil ativo: ${motor.activeProfileId.displayName} (v${activeProfile.version})',
                ),
                trailing: TextButton(
                  onPressed: () {
                    guard.logout();
                    setState(() {});
                  },
                  child: const Text('Encerrar'),
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Perfis do MotorCentralGeracaoEdicao',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final p in RestrictionProfileId.values)
                          ChoiceChip(
                            label: Text(p.displayName),
                            selected: motor.activeProfileId == p,
                            onSelected: (_) => motor.switchActiveProfile(
                              p,
                              author: guard.configuredUsername ?? 'admin',
                            ),
                          ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Text(
                      motor.activeProfileId.summary,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Regras Editáveis (Módulo 1 & Módulo 2)',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 8),
                    for (final rule in activeProfile.rules)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(rule.title),
                        subtitle: Text(
                          '${rule.scope.label} · ${rule.enabled ? "Ativa" : "Inativa"}'
                          '${rule.maxNumericLimit != null ? " · Máx ${rule.maxNumericLimit}" : ""}'
                          '${rule.blockedTerms.isNotEmpty ? "\nTermos: ${rule.blockedTerms.join(', ')}" : ""}',
                        ),
                        isThreeLine: rule.blockedTerms.isNotEmpty,
                        trailing: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            IconButton(
                              onPressed: () => _showEditRuleDialog(rule),
                              icon: const Icon(Icons.edit_outlined),
                            ),
                            if (rule.isCustom)
                              IconButton(
                                onPressed: () {
                                  final res = motor.deleteCustomRule(
                                    profileId: motor.activeProfileId,
                                    ruleId: rule.id,
                                  );
                                  ScaffoldMessenger.of(context).showSnackBar(
                                    SnackBar(content: Text(res.message)),
                                  );
                                },
                                icon: const Icon(Icons.delete_outline),
                              ),
                          ],
                        ),
                      ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Adicionar Nova Regra Personalizada',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 8),
                    TextField(
                      controller: _newRuleTitleCtrl,
                      decoration: const InputDecoration(
                        labelText: 'Título da regra',
                        border: OutlineInputBorder(),
                      ),
                    ),
                    const SizedBox(height: 8),
                    TextField(
                      controller: _newRuleDescCtrl,
                      decoration: const InputDecoration(
                        labelText: 'Descrição',
                        border: OutlineInputBorder(),
                      ),
                    ),
                    const SizedBox(height: 8),
                    DropdownButtonFormField<RuleScope>(
                      value: _newRuleScope,
                      decoration: const InputDecoration(
                        labelText: 'Escopo',
                        border: OutlineInputBorder(),
                      ),
                      items: [
                        for (final s in RuleScope.values)
                          DropdownMenuItem(value: s, child: Text(s.label)),
                      ],
                      onChanged: (v) {
                        if (v != null) setState(() => _newRuleScope = v);
                      },
                    ),
                    const SizedBox(height: 8),
                    TextField(
                      controller: _newRuleTermsCtrl,
                      decoration: const InputDecoration(
                        labelText: 'Termos bloqueados (vírgula)',
                        border: OutlineInputBorder(),
                      ),
                    ),
                    const SizedBox(height: 10),
                    Align(
                      alignment: Alignment.centerRight,
                      child: FilledButton(
                        onPressed: () {
                          final res = motor.addCustomRule(
                            profileId: motor.activeProfileId,
                            title: _newRuleTitleCtrl.text,
                            description: _newRuleDescCtrl.text,
                            scope: _newRuleScope,
                            blockedTerms: _newRuleTermsCtrl.text
                                .split(',')
                                .map((e) => e.trim())
                                .where((e) => e.isNotEmpty)
                                .toList(),
                          );
                          if (res.accepted) {
                            _newRuleTitleCtrl.clear();
                            _newRuleDescCtrl.clear();
                            _newRuleTermsCtrl.clear();
                          }
                          ScaffoldMessenger.of(context).showSnackBar(
                            SnackBar(content: Text(res.message)),
                          );
                        },
                        child: const Text('Criar Regra'),
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Salvaguardas Imutáveis do Núcleo',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 8),
                    for (final s in MotorCentralGeracaoEdicao.immutableCoreSafeguards)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        leading: const Icon(Icons.lock_outline),
                        title: Text(s.title),
                        subtitle: Text('${s.description}\n${s.nonRemovableReason}'),
                        isThreeLine: true,
                      ),
                    const Divider(height: 20),
                    Text(
                      'Transparência de Filtros de Terceiros',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 6),
                    for (final info in MotorCentralGeracaoEdicao.thirdPartyFilterDisclosures)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(info.componentName),
                        subtitle: Text(
                            '${info.licenseName} · ${info.behaviorSummary}'),
                      ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text(
                          'Relatórios Admin de Falhas (${reportsRepo.reports.length})',
                          style: Theme.of(context)
                              .textTheme
                              .titleSmall
                              ?.copyWith(fontWeight: FontWeight.bold),
                        ),
                        if (reportsRepo.reports.any((r) => r.resolved))
                          TextButton(
                            onPressed: reportsRepo.clearResolvedReports,
                            child: const Text('Limpar resolvidos'),
                          ),
                      ],
                    ),
                    if (reportsRepo.reports.isEmpty)
                      const Text(
                          'Nenhuma falha silenciosa dos Módulos 1 ou 2 registrada.')
                    else
                      for (final r in reportsRepo.reports)
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: Text('${r.stage} · ${r.failedModules.join(", ")}'),
                          subtitle: Text(
                            '${r.summaryText}\nStatus: ${r.resolved ? "Resolvido" : "Pendente"}',
                          ),
                          isThreeLine: true,
                          trailing: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              if (!r.resolved)
                                IconButton(
                                  tooltip: 'Marcar resolvido',
                                  onPressed: () =>
                                      reportsRepo.markResolved(r.reportId),
                                  icon: const Icon(Icons.check_circle_outline),
                                ),
                              IconButton(
                                tooltip: 'Excluir relatório',
                                onPressed: () =>
                                    reportsRepo.deleteReport(r.reportId),
                                icon: const Icon(Icons.delete_outline),
                              ),
                            ],
                          ),
                        ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Auditoria de Alterações (${motor.auditLog.length})',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 6),
                    for (final log in motor.auditLog.take(12))
                      Text(
                        '• [${log.action}] ${log.detail} (v${log.versionAfter})',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                  ],
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}
