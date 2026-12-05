import 'dart:io';
import 'dart:typed_data';
import 'package:crypto/crypto.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

class PrivateImageStorage {
  Directory? _rootDir;

  Future<Directory> getRootDir() async {
    if (_rootDir != null) return _rootDir!;
    final appDir = await getApplicationDocumentsDirectory();
    final dir = Directory(p.join(appDir.path, 'nexaforge_private'));
    if (!dir.existsSync()) {
      dir.createSync(recursive: true);
    }
    _rootDir = dir;
    return dir;
  }

  Future<File> savePrivateBytes({
    required String projectId,
    required String folderName,
    required String fileName,
    required Uint8List bytes,
  }) async {
    final root = await getRootDir();
    final safeProject = projectId.replaceAll(RegExp(r'[^a-zA-Z0-9_-]'), '_');
    final safeFolder = folderName.replaceAll(RegExp(r'[^a-zA-Z0-9_-]'), '_');
    final safeFile = fileName.replaceAll(RegExp(r'[^a-zA-Z0-9_.-]'), '_');
    final targetDir = Directory(p.join(root.path, safeProject, safeFolder));
    if (!targetDir.existsSync()) {
      targetDir.createSync(recursive: true);
    }
    final outFile = File(p.join(targetDir.path, safeFile));
    await outFile.writeAsBytes(bytes, flush: true);
    return outFile;
  }

  Future<String> computeFileSha256(File file) async {
    final bytes = await file.readAsBytes();
    return sha256.convert(bytes).toString();
  }
}
