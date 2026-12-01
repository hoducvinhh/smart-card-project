import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';

class ChangePinScreen extends StatefulWidget {
  final MobileCardApi api;
  final String cardUid;

  const ChangePinScreen({super.key, required this.api, required this.cardUid});

  @override
  State<ChangePinScreen> createState() => _ChangePinScreenState();
}

class _ChangePinScreenState extends State<ChangePinScreen> {
  final _formKey = GlobalKey<FormState>();
  final _oldPinController = TextEditingController();
  final _newPinController = TextEditingController();
  final _confirmPinController = TextEditingController();
  bool _submitting = false;
  String? _error;

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _submitting = true;
      _error = null;
    });

    try {
      await widget.api.changePin(
        cardUid: widget.cardUid,
        oldPin: _oldPinController.text.trim(),
        newPin: _newPinController.text.trim(),
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Đổi mã PIN thành công! Vui lòng dùng PIN mới cho lần mở thẻ sau.')),
      );
      Navigator.of(context).pop(_newPinController.text.trim());
    } on MobileApiException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  void dispose() {
    _oldPinController.dispose();
    _newPinController.dispose();
    _confirmPinController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Đổi mã PIN thẻ')),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Form(
          key: _formKey,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                'Thẻ: ${widget.cardUid}',
                style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
              ),
              const SizedBox(height: 6),
              const Text(
                'Hệ thống sẽ giải mã DEK bằng PIN cũ và bọc lại bằng PIN mới, toàn bộ hồ sơ và ảnh cũ được giữ nguyên.',
                style: TextStyle(color: Colors.black54, fontSize: 13),
              ),
              const SizedBox(height: 20),
              if (_error != null) ...[
                Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: Colors.red.shade50,
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: Colors.red.shade200),
                  ),
                  child: Text(_error!, style: TextStyle(color: Colors.red.shade900)),
                ),
                const SizedBox(height: 16),
              ],
              TextFormField(
                controller: _oldPinController,
                obscureText: true,
                keyboardType: TextInputType.number,
                maxLength: 6,
                decoration: const InputDecoration(
                  labelText: 'Mã PIN hiện tại (6 số)',
                  border: OutlineInputBorder(),
                ),
                validator: (v) => (v == null || !RegExp(r'^\d{6}$').hasMatch(v.trim()))
                    ? 'Nhập đúng 6 chữ số'
                    : null,
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _newPinController,
                obscureText: true,
                keyboardType: TextInputType.number,
                maxLength: 6,
                decoration: const InputDecoration(
                  labelText: 'Mã PIN mới (6 số)',
                  border: OutlineInputBorder(),
                ),
                validator: (v) {
                  if (v == null || !RegExp(r'^\d{6}$').hasMatch(v.trim())) {
                    return 'Nhập đúng 6 chữ số';
                  }
                  if (v.trim() == _oldPinController.text.trim()) {
                    return 'PIN mới phải khác PIN hiện tại';
                  }
                  return null;
                },
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _confirmPinController,
                obscureText: true,
                keyboardType: TextInputType.number,
                maxLength: 6,
                decoration: const InputDecoration(
                  labelText: 'Xác nhận mã PIN mới',
                  border: OutlineInputBorder(),
                ),
                validator: (v) => v?.trim() != _newPinController.text.trim()
                    ? 'PIN xác nhận không khớp'
                    : null,
              ),
              const SizedBox(height: 20),
              FilledButton(
                onPressed: _submitting ? null : _submit,
                child: Text(_submitting ? 'Đang xử lý...' : 'Xác nhận đổi PIN'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
