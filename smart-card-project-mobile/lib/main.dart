import 'package:flutter/material.dart';
import 'screens/pin_verify_screen.dart';
import 'services/mobile_card_api.dart';

void main() {
  runApp(SmartCardMobileApp(api: MobileCardApi()));
}

class SmartCardMobileApp extends StatelessWidget {
  final MobileCardApi api;

  const SmartCardMobileApp({super.key, required this.api});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Smart Card Library',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.teal),
        useMaterial3: true,
      ),
      home: PinVerifyScreen(api: api),
    );
  }
}
