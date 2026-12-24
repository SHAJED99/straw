import 'package:flutter_test/flutter_test.dart';
import 'package:get/get.dart';
import 'package:straw/main.dart';

void main() {
  setUp(() => Get.testMode = true);
  tearDown(Get.reset);

  testWidgets('placeholder app shows the name', (tester) async {
    await tester.pumpWidget(const StrawApp());
    expect(find.text('Straw'), findsOneWidget);
  });
}
