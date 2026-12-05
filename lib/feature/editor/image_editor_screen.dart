import 'dart:io';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';

class ImageEditorScreen extends StatefulWidget {
  final StudioStateController controller;

  const ImageEditorScreen({
    super.key,
    required this.controller,
  });

  @override
  State<ImageEditorScreen> createState() => _ImageEditorScreenState();
}

class _ImageEditorScreenState extends State<ImageEditorScreen> {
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

  Future<void> _pickImage() async {
    final picker = ImagePicker();
    final picked = await picker.pickImage(source: ImageSource.gallery);
    if (picked == null) return;
    await widget.controller.importImageFromPath(picked.path);
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    final imgPath = controller.importedImagePath;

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
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(
                      'Importação & Edição Base',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    if (imgPath != null)
                      Text(
                        '${controller.importedWidth}×${controller.importedHeight} px',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                if (imgPath != null && File(imgPath).existsSync())
                  ClipRRect(
                    borderRadius: BorderRadius.circular(12),
                    child: Image.file(
                      File(imgPath),
                      height: 240,
                      width: double.infinity,
                      fit: BoxFit.contain,
                    ),
                  )
                else
                  Container(
                    height: 180,
                    width: double.infinity,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(12),
                      color: Theme.of(context)
                          .colorScheme
                          .surfaceContainerHighest,
                    ),
                    child: const Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(Icons.add_photo_alternate_outlined, size: 42),
                        SizedBox(height: 8),
                        Text('Nenhuma imagem importada no estúdio'),
                      ],
                    ),
                  ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    FilledButton.icon(
                      onPressed: _pickImage,
                      icon: const Icon(Icons.photo_library),
                      label: Text(
                          imgPath == null ? 'Importar Foto' : 'Trocar Foto'),
                    ),
                    OutlinedButton.icon(
                      onPressed:
                          imgPath == null ? null : controller.rotateImported90,
                      icon: const Icon(Icons.rotate_right),
                      label: const Text('Girar 90°'),
                    ),
                    IconButton(
                      tooltip: 'Desfazer imagem',
                      onPressed: controller.canUndoImage
                          ? controller.undoImageEdit
                          : null,
                      icon: const Icon(Icons.undo),
                    ),
                    IconButton(
                      tooltip: 'Refazer imagem',
                      onPressed: controller.canRedoImage
                          ? controller.redoImageEdit
                          : null,
                      icon: const Icon(Icons.redo),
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
                  'Prompt Rápido Pós-Importação',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _posCtrl,
                  maxLines: 3,
                  onChanged: (v) => controller.updatePrompts(v, _negCtrl.text,
                      recordUndo: false),
                  decoration: const InputDecoration(
                    labelText: 'Prompt positivo',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _negCtrl,
                  maxLines: 2,
                  onChanged: (v) => controller.updatePrompts(_posCtrl.text, v,
                      recordUndo: false),
                  decoration: const InputDecoration(
                    labelText: 'Prompt negativo',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 8),
                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton.icon(
                    onPressed: () {
                      controller.updatePrompts(_posCtrl.text, _negCtrl.text);
                      controller.navigateTo(Routes.promptStudio);
                    },
                    icon: const Icon(Icons.tune),
                    label: const Text('Abrir Prompt Studio (Pesos)'),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                onPressed: imgPath == null
                    ? null
                    : () => controller.navigateTo(Routes.selection),
                icon: const Icon(Icons.layers),
                label: const Text('Ir para IA 1 (Seleção)'),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: OutlinedButton.icon(
                onPressed: () => controller.navigateTo(Routes.generation),
                icon: const Icon(Icons.auto_fix_high),
                label: const Text('Ir para Geração'),
              ),
            ),
          ],
        ),
      ],
    );
  }
}
