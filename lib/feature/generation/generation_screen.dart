import 'dart:io';
import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../domain/model/generation_models.dart';

class GenerationScreen extends StatelessWidget {
  final StudioStateController controller;

  const GenerationScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final activeAi = SelectableAiProfile.byId(controller.selectedAiId);
    final res1 = controller.lastGenerationResult;
    final res2 = controller.secondPassResult;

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
                  'Motor de Geração Neural (6 IAs Registradas)',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 10),
                DropdownButtonFormField<String>(
                  value: controller.selectedAiId,
                  decoration: const InputDecoration(
                    labelText: 'Modelo de IA selecionado',
                    border: OutlineInputBorder(),
                  ),
                  items: [
                    for (final ai in SelectableAiProfile.registeredSixAis)
                      DropdownMenuItem(
                        value: ai.id,
                        child: Text('${ai.name} (${ai.definition})'),
                      ),
                  ],
                  onChanged: (v) {
                    if (v != null) controller.setSelectedAiId(v);
                  },
                ),
                const SizedBox(height: 8),
                Text(
                  '${activeAi.shortDescription} · Repo: ${activeAi.sourceRepo} (${activeAi.approxDownloadLabel})',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  children: [
                    for (final mode in GenerationMode.values)
                      ChoiceChip(
                        label: Text(mode.wireValue.toUpperCase()),
                        selected: controller.generationMode == mode,
                        onSelected: activeAi.supportedModes.contains(mode)
                            ? (_) => controller.setGenerationMode(mode)
                            : null,
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                DropdownButtonFormField<QualityProfileId>(
                  value: controller.qualityProfile,
                  decoration: const InputDecoration(
                    labelText: 'Perfil de Resolução CPU',
                    border: OutlineInputBorder(),
                  ),
                  items: [
                    for (final p in QualityProfileId.values)
                      DropdownMenuItem(value: p, child: Text(p.displayName)),
                  ],
                  onChanged: (v) {
                    if (v != null) controller.setQualityProfile(v);
                  },
                ),
                const SizedBox(height: 12),
                Text('Steps: ${controller.steps}'),
                Slider(
                  value: controller.steps.toDouble().clamp(4, 25),
                  min: 4,
                  max: 25,
                  divisions: 21,
                  onChanged: (v) =>
                      controller.updateGenerationParams(steps: v.round()),
                ),
                Text('CFG: ${controller.cfg.toStringAsFixed(1)}'),
                Slider(
                  value: controller.cfg.clamp(1.0, 15.0),
                  min: 1.0,
                  max: 15.0,
                  divisions: 28,
                  onChanged: (v) => controller.updateGenerationParams(cfg: v),
                ),
                if (controller.generationMode != GenerationMode.txt2img) ...[
                  Text(
                    'Denoise: ${controller.denoiseStrength.toStringAsFixed(2)}',
                  ),
                  Slider(
                    value: controller.denoiseStrength.clamp(0.10, 0.95),
                    min: 0.10,
                    max: 0.95,
                    divisions: 17,
                    onChanged: (v) => controller.updateGenerationParams(
                      denoiseStrength: v,
                    ),
                  ),
                ],
                Row(
                  children: [
                    Expanded(
                      child: DropdownButtonFormField<String>(
                        value: controller.scheduler,
                        decoration: const InputDecoration(
                          labelText: 'Scheduler',
                          border: OutlineInputBorder(),
                          isDense: true,
                        ),
                        items: [
                          for (final s
                              in LocalDreamWireProtocol.supportedSchedulers)
                            DropdownMenuItem(value: s, child: Text(s)),
                        ],
                        onChanged: (v) {
                          if (v != null) {
                            controller.updateGenerationParams(scheduler: v);
                          }
                        },
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: InputDecorator(
                        decoration: const InputDecoration(
                          labelText: 'Seed',
                          border: OutlineInputBorder(),
                          isDense: true,
                        ),
                        child: Row(
                          mainAxisAlignment: MainAxisAlignment.spaceBetween,
                          children: [
                            Text('${controller.seed}'),
                            InkWell(
                              onTap: () => controller.updateGenerationParams(
                                seed: DateTime.now().millisecondsSinceEpoch %
                                    99999,
                              ),
                              child: const Icon(Icons.casino_outlined, size: 18),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        if (controller.isBusy) ...[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  LinearProgressIndicator(value: controller.busyProgress),
                  const SizedBox(height: 8),
                  Text(controller.busyMessage),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
        ],
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                onPressed: controller.isBusy
                    ? null
                    : () => controller.runGeneration(isSecondPass: false),
                icon: const Icon(Icons.play_arrow),
                label: const Text('Executar 1ª IA'),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: OutlinedButton.icon(
                onPressed: (controller.isBusy || res1 == null || !res1.success)
                    ? null
                    : () => controller.runGeneration(isSecondPass: true),
                icon: const Icon(Icons.layers),
                label: const Text('2ª IA (Mesmo Prompt)'),
              ),
            ),
          ],
        ),
        if (res1 != null) ...[
          const SizedBox(height: 14),
          _ResultCard(title: 'Resultado · 1ª Passagem', result: res1),
        ],
        if (res2 != null) ...[
          const SizedBox(height: 12),
          _ResultCard(title: 'Resultado · 2ª IA Pós-Geração', result: res2),
        ],
      ],
    );
  }
}

class _ResultCard extends StatelessWidget {
  final String title;
  final GenerationResult result;

  const _ResultCard({required this.title, required this.result});

  @override
  Widget build(BuildContext context) {
    final path = result.outputImagePath;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              title,
              style: Theme.of(context)
                  .textTheme
                  .titleSmall
                  ?.copyWith(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 8),
            if (!result.success)
              Text(
                result.errorMessage ?? 'Execução bloqueada ou com falha.',
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              )
            else ...[
              if (path != null && File(path).existsSync())
                ClipRRect(
                  borderRadius: BorderRadius.circular(12),
                  child: Image.file(
                    File(path),
                    height: 240,
                    width: double.infinity,
                    fit: BoxFit.contain,
                  ),
                ),
              const SizedBox(height: 8),
              Text(
                'Seed ${result.usedSeed} · ${result.durationMillis} ms',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
            for (final w in result.restrictionFailureWarnings)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text(
                  'Aviso: $w',
                  style: TextStyle(
                    color: Theme.of(context).colorScheme.tertiary,
                    fontSize: 12,
                  ),
                ),
              ),
            if (result.adminReportId != null)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text(
                  'Relatório Admin gerado: ${result.adminReportId}',
                  style: Theme.of(context).textTheme.labelSmall,
                ),
              ),
          ],
        ),
      ),
    );
  }
}
