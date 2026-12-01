import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:smart_card_mobile/main.dart';
import 'package:smart_card_mobile/services/mobile_card_api.dart';

void main() {
  testWidgets('SmartCardMobileApp renders PIN verification screen and opens settings', (tester) async {
    await tester.pumpWidget(SmartCardMobileApp(api: MobileCardApi()));
    await tester.pumpAndSettle();

    expect(find.text('Thẻ Thư Viện Thông Minh'), findsOneWidget);
    expect(find.text('Card UID'), findsOneWidget);
    expect(find.text('Mã PIN (6 chữ số)'), findsOneWidget);

    await tester.tap(find.byIcon(Icons.settings));
    await tester.pumpAndSettle();

    expect(find.text('Cài đặt kết nối'), findsOneWidget);
    expect(find.text('Test Connection & Lưu'), findsOneWidget);
  });
}
