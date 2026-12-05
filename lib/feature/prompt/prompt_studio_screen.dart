import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';
import '../../prompt/prompt_weight_editor.dart';

class PromptStudioScreen extends StatefulWidget {
  final StudioStateController controller;

  const PromptStudioScreen({
    super.key,
    required this.controller,
  });

  @override
  State<PromptStudioScreen> createState() => _PromptStudioScreenState();
}

class _PromptStudioScreenState extends State<PromptStudioScreen> {
  late final TextEditingController _posCtrl;
  late final TextEditingController _negCtrl;

  @override
  void initState() {
    super.initState();
    _posCtrl = TextEditingController(text: widget.controller.positivePrompt);
    _negCtrl = TextEditingController(text: widget.controller.negativePrompt);
  }

  @override
  void dispose() {
    _posCtrl.dispose();
    _negCtrl.dispose();
    super.dispose();
  }

  void _syncFromController() {
    if (_posCtrl.text != widget.controller.positivePrompt) {
      _posCtrl.text = widget.controller.positivePrompt;
    }
    if (_negCtrl.text != widget.controller.negativePrompt) {
      _negCtrl.text = widget.controller.negativePrompt;
    }
  }

  void _adjustSegmentWeight(PromptSelectionResolution seg, double delta) {
    final nextWeight = PromptWeightEditor.stepWeight(
      seg.currentWeight,
      delta: delta,
    );
    final updated = PromptWeightEditor.applyWeightToSelection(
      widget.controller.positivePrompt,
      seg,
      nextWeight,
    );
    widget.controller.updatePrompts(updated, widget.controller.negativePrompt);
    _syncFromController();
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    _syncFromController();
    final segments =
        PromptWeightEditor.listCommaSegments(controller.positivePrompt);

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        'Editor de Prompts & Pesos (0.1–2.0)',
                        style: Theme.of(context)
                            .textTheme
                            .titleSmall
                            ?.copyWith(fontWeight: FontWeight.bold),
                      ),
                    ),
                    IconButton(
                      tooltip: 'Desfazer prompt',
                      onPressed: controller.promptUndoStack.canUndo
                          ? () {
                              controller.promptUndo();
                              _syncFromController();
                            }
                          : null,
                      icon: const Icon(Icons.undo),
                    ),
                    IconButton(
                      tooltip: 'Refazer prompt',
                      onPressed: controller.promptUndoStack.canRedo
                          ? () {
                              controller.promptRedo();
                              _syncFromController();
                            }
                          : null,
                      icon: const Icon(Icons.redo),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _posCtrl,
                  maxLines: 3,
                  onChanged: (v) =>
                      controller.updatePrompts(v, _negCtrl.text),
                  decoration: const InputDecoration(
                    labelText: 'Prompt Positivo',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _negCtrl,
                  maxLines: 2,
                  onChanged: (v) =>
                      controller.updatePrompts(_posCtrl.text, v),
                  decoration: const InputDecoration(
                    labelText: 'Prompt Negativo',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                Row(
                  children: [
                    OutlinedButton.icon(
                      onPressed: () {
                        controller.saveCurrentPromptEntry();
                        ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(
                              content: Text('Prompt salvo no histórico.')),
                        );
                      },
                      icon: const Icon(Icons.bookmark_add_outlined),
                      label: const Text('Salvar Prompt'),
                    ),
                    const SizedBox(width: 8),
                    FilledButton.tonalIcon(
                      onPressed: () =>
                          controller.navigateTo(Routes.generation),
                      icon: const Icon(Icons.auto_fix_high),
                      label: const Text('Usar na Geração'),
                    ),
                  ],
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
                  'Segmentos Ponderáveis',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),
                if (segments.isEmpty)
                  const Text('Digite termos separados por vírgula acima.')
                else
                  for (final seg in segments)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: Text(seg.cleanText),
                      subtitle: Text(
                        'Peso atual: ${PromptWeightEditor.formatWeight(seg.currentWeight)}',
                      ),
                      trailing: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          IconButton(
                            onPressed: () => _adjustSegmentWeight(seg, -0.1),
                            icon: const Icon(Icons.remove_circle_outline),
                          ),
                          Text(
                            PromptWeightEditor.formatWeight(seg.currentWeight),
                            style: const TextStyle(fontWeight: FontWeight.bold),
                          ),
                          IconButton(
                            onPressed: () => _adjustSegmentWeight(seg, 0.1),
                            icon: const Icon(Icons.add_circle_outline),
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
                  'Presets Rápidos',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),
                for (final preset in PromptWeightEditor.builtinPresets)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(preset.name),
                    subtitle: Text(preset.description),
                    trailing: TextButton(
                      onPressed: () {
                        controller.applyPromptPreset(preset);
                        _syncFromController();
                      },
                      child: const Text('Aplicar'),
                    ),
                  ),
              ],
            ),
          ),
        ),
        if (controller.savedPrompts.isNotEmpty) ...[
          const SizedBox(height: 12),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Prompts Salvos (${controller.savedPrompts.length})',
                    style: Theme.of(context)
                        .textTheme
                        .titleSmall
                        ?.copyWith(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 8),
                  for (final entry in controller.savedPrompts)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: Text(entry.positive, maxLines: 2),
                      subtitle: Text('Neg: ${entry.negative}', maxLines: 1),
                      trailing: TextButton(
                        onPressed: () {
                          controller.updatePrompts(
                              entry.positive, entry.negative);
                          _syncFromController();
                        },
                        child: const Text('Carregar'),
                      ),
                    ),
                ],
              ),
            ),
          ),
        ],
      ],
    );
  }
}
