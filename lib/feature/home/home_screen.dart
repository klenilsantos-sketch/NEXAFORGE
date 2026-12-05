import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../domain/model/generation_models.dart';
import '../../navigation/routes.dart';

class HomeScreen extends StatelessWidget {
  final StudioStateController controller;

  const HomeScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final activeAi = SelectableAiProfile.byId(controller.selectedAiId);
    final profile = controller.motorCentral.activeProfileId;
    final openReports = controller
        .motorCentral.adminReportsRepository.reports
        .where((r) => !r.resolved)
        .length;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          color: Theme.of(context).colorScheme.primaryContainer,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Área Interna Técnica — NexaForge Studio',
                  style: Theme.of(context)
                      .textTheme
                      .titleMedium
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                Text(
                  'Fluxo completo: Editor -> IA 1 (Seleção & Lock) -> IA 2 (Refino de Máscaras) -> Motor Central (Módulos 1 e 2) -> Geração Local (1ª e 2ª passagem).',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    Chip(label: Text('Perfil: ${profile.displayName}')),
                    Chip(label: Text('IA: ${activeAi.name}')),
                    Chip(label: Text('Alertas Admin: $openReports')),
                  ],
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),
        Text(
          'Módulos do Estúdio',
          style: Theme.of(context)
              .textTheme
              .titleSmall
              ?.copyWith(fontWeight: FontWeight.bold),
        ),
        const SizedBox(height: 8),
        _NavCard(
          icon: Icons.photo_library_outlined,
          title: '1. Editor de Imagem',
          subtitle: controller.importedImagePath == null
              ? 'Importar foto da galeria, girar 90°, desfazer/refazer'
              : 'Imagem ativa: ${controller.importedWidth}x${controller.importedHeight} px',
          onTap: () => controller.navigateTo(Routes.imageEditor),
        ),
        _NavCard(
          icon: Icons.layers_outlined,
          title: '2. IA 1 · Seleção e Travamento (Lock)',
          subtitle: controller.selectionPackage == null
              ? 'Segmentar pessoa, rosto, cabelo, roupa e fundo'
              : '${controller.selectionPackage!.masks.length} regiões · '
                  '${controller.selectionPackage!.approved ? "Aprovada SHA-256" : "Pendente aprovação"}',
          onTap: () => controller.navigateTo(Routes.selection),
        ),
        _NavCard(
          icon: Icons.auto_awesome_outlined,
          title: '3. IA 2 · Refinamento de Máscara',
          subtitle: controller.refinementReport == null
              ? 'Suavizar bordas pré-geração sem vazar em regiões travadas'
              : controller.refinementReport!.engineUsed,
          onTap: () => controller.navigateTo(Routes.refinement),
        ),
        _NavCard(
          icon: Icons.auto_fix_high,
          title: '4. Geração Neural (1ª e 2ª IA)',
          subtitle: '6 IAs registradas · TXT2IMG, IMG2IMG e INPAINT',
          onTap: () => controller.navigateTo(Routes.generation),
        ),
        _NavCard(
          icon: Icons.tune,
          title: '5. Prompt Studio',
          subtitle: 'Pesos segmentados (0.1–2.0), presets e histórico',
          onTap: () => controller.navigateTo(Routes.promptStudio),
        ),
        _NavCard(
          icon: Icons.shield_outlined,
          title: '6. Central de Restrições & Personalização',
          subtitle: 'Módulo 1 (Geração), Módulo 2 (Máscaras), Motor Central e Relatórios',
          onTap: () => controller.navigateTo(Routes.customization),
        ),
        _NavCard(
          icon: Icons.history,
          title: '7. Histórico & Backups SHA-256',
          subtitle:
              '${controller.history.length} gerações · ${controller.studioBackups.length} snapshots',
          onTap: () => controller.navigateTo(Routes.history),
        ),
        const SizedBox(height: 12),
        OutlinedButton.icon(
          onPressed: controller.returnToCommercialStore,
          icon: const Icon(Icons.storefront_outlined),
          label: const Text('Voltar à Vitrine Comercial de Veículos'),
        ),
      ],
    );
  }
}

class _NavCard extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  const _NavCard({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: const EdgeInsets.only(bottom: 10),
      child: ListTile(
        leading: Icon(icon, color: Theme.of(context).colorScheme.primary),
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w600)),
        subtitle: Text(subtitle),
        trailing: const Icon(Icons.chevron_right),
        onTap: onTap,
      ),
    );
  }
}
