import 'package:flutter_test/flutter_test.dart';
import 'package:nexaforge_studio/main.dart';

void main() {
  testWidgets('AutoVitrine Nexa inicia isolada da área interna técnica',
      (WidgetTester tester) async {
    await tester.pumpWidget(const NexaForgeFlutterApp());

    expect(find.text('AutoVitrine Nexa'), findsWidgets);
    expect(find.text('Ver Catálogo'), findsOneWidget);
    expect(find.text('MotorCentralGeracaoEdicao'), findsNothing);
  });
}
