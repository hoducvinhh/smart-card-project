import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';
import 'connection_settings_screen.dart';
import 'profile_screen.dart';

class PinVerifyScreen extends StatefulWidget {
  final MobileCardApi api;

  const PinVerifyScreen({super.key, required this.api});

  @override
  State<PinVerifyScreen> createState() => _PinVerifyScreenState();
}

class _PinVerifyScreenState extends State<PinVerifyScreen> {
  final _cardUidController = TextEditingController();
  final _pinController = TextEditingController();

  CardStatusResponse? _cardStatus;
  bool _checkingStatus = false;
  bool _verifying = false;
  String? _errorMessage;

  @override
  void initState() {
    super.initState();
    _loadLastUid();
  }

  Future<void> _loadLastUid() async {
    final lastUid = await widget.api.getLastCardUid();
    if (lastUid != null && lastUid.isNotEmpty && mounted) {
      setState(() => _cardUidController.text = lastUid);
    }
  }

  Future<void> _checkStatus({bool clearError = true}) async {
    final uid = _cardUidController.text.trim();
    if (uid.isEmpty) {
      setState(() => _errorMessage = 'Vui lòng nhập mã Card UID.');
      return;
    }

    setState(() {
      _checkingStatus = true;
      if (clearError) {
        _errorMessage = null;
      }
    });

    try {
      final status = await widget.api.getCardStatus(uid);
      if (!mounted) return;
      setState(() => _cardStatus = status);
    } on MobileApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _cardStatus = null;
        _errorMessage = e.message;
      });
    } finally {
      if (mounted) setState(() => _checkingStatus = false);
    }
  }

  Future<void> _verifyPin() async {
    final uid = _cardUidController.text.trim();
    final pin = _pinController.text.trim();
    if (uid.isEmpty) {
      setState(() => _errorMessage = 'Vui lòng nhập mã Card UID.');
      return;
    }
    if (!RegExp(r'^\d{6}$').hasMatch(pin)) {
      setState(() => _errorMessage = 'Mã PIN phải gồm đúng 6 chữ số.');
      return;
    }

    setState(() {
      _verifying = true;
      _errorMessage = null;
    });

    try {
      final result = await widget.api.verifyPin(uid, pin);
      if (!mounted) return;
      _pinController.clear();
      await Navigator.of(context).push(
        MaterialPageRoute(
          builder: (_) => ProfileScreen(
            api: widget.api,
            initialData: result,
            verifiedPin: pin,
          ),
        ),
      );
      await _checkStatus();
    } on MobileApiException catch (e) {
      if (!mounted) return;
      setState(() => _errorMessage = e.message);
      await _checkStatus(clearError: false);
    } catch (e) {
      if (!mounted) return;
      setState(() => _errorMessage = 'Lỗi không xác định: $e');
    } finally {
      if (mounted) setState(() => _verifying = false);
    }
  }

  @override
  void dispose() {
    _cardUidController.dispose();
    _pinController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Smart Card Thư viện'),
        actions: [
          IconButton(
            tooltip: 'Cài đặt kết nối',
            icon: const Icon(Icons.settings),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => ConnectionSettingsScreen(api: widget.api)),
            ),
          ),
        ],
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Container(
              padding: const EdgeInsets.all(20),
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  colors: [Colors.teal.shade700, Colors.teal.shade900],
                ),
                borderRadius: BorderRadius.circular(18),
              ),
              child: const Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Icon(Icons.credit_card, color: Colors.white, size: 36),
                  SizedBox(height: 12),
                  Text(
                    'Thẻ Thư Viện Thông Minh',
                    style: TextStyle(color: Colors.white, fontSize: 20, fontWeight: FontWeight.bold),
                  ),
                  SizedBox(height: 4),
                  Text(
                    'Nhập UID thẻ và mã PIN 6 số để giải mã hồ sơ cá nhân AES-256-GCM',
                    style: TextStyle(color: Colors.white70, fontSize: 13),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 20),
            Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: _cardUidController,
                    decoration: const InputDecoration(
                      labelText: 'Card UID',
                      hintText: 'CARD-2026-001',
                      border: OutlineInputBorder(),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                OutlinedButton(
                  onPressed: _checkingStatus ? null : _checkStatus,
                  style: OutlinedButton.styleFrom(padding: const EdgeInsets.symmetric(vertical: 18, horizontal: 14)),
                  child: _checkingStatus
                      ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Text('Kiểm tra'),
                ),
              ],
            ),
            if (_cardStatus != null) ...[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: _cardStatus!.usable ? Colors.teal.shade50 : Colors.orange.shade50,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(
                    color: _cardStatus!.usable ? Colors.teal.shade200 : Colors.orange.shade300,
                  ),
                ),
                child: Text(
                  _cardStatus!.usable
                      ? 'Trạng thái: ${_cardStatus!.status} • Lượt thử PIN còn lại: ${_cardStatus!.pinAttemptsRemaining}/${_cardStatus!.maxPinAttempts}'
                      : 'Thẻ hiện ở trạng thái ${_cardStatus!.status} và không thể sử dụng. Vui lòng liên hệ Thủ thư.',
                  style: TextStyle(
                    fontWeight: FontWeight.w500,
                    color: _cardStatus!.usable ? Colors.teal.shade900 : Colors.orange.shade900,
                  ),
                ),
              ),
            ],
            const SizedBox(height: 16),
            TextField(
              controller: _pinController,
              obscureText: true,
              keyboardType: TextInputType.number,
              maxLength: 6,
              decoration: const InputDecoration(
                labelText: 'Mã PIN (6 chữ số)',
                border: OutlineInputBorder(),
                prefixIcon: Icon(Icons.lock_outline),
              ),
            ),
            if (_errorMessage != null) ...[
              const SizedBox(height: 8),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: Colors.red.shade50,
                  borderRadius: BorderRadius.circular(10),
                  border: Border.all(color: Colors.red.shade200),
                ),
                child: Text(_errorMessage!, style: TextStyle(color: Colors.red.shade900)),
              ),
            ],
            const SizedBox(height: 16),
            FilledButton.icon(
              onPressed: _verifying ? null : _verifyPin,
              icon: _verifying
                  ? const SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
                    )
                  : const Icon(Icons.lock_open),
              label: Text(_verifying ? 'Đang xác thực...' : 'Xác thực PIN & Mở thẻ'),
            ),
          ],
        ),
      ),
    );
  }
}
