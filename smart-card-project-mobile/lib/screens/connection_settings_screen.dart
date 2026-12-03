import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';

class ConnectionSettingsScreen extends StatefulWidget {
  final MobileCardApi api;

  const ConnectionSettingsScreen({super.key, required this.api});

  @override
  State<ConnectionSettingsScreen> createState() => _ConnectionSettingsScreenState();
}

class _ConnectionSettingsScreenState extends State<ConnectionSettingsScreen> {
  final _urlController = TextEditingController();
  bool _testing = false;
  String? _statusMessage;
  bool _isSuccess = false;

  @override
  void initState() {
    super.initState();
    _loadCurrentUrl();
  }

  Future<void> _loadCurrentUrl() async {
    final url = await widget.api.getBaseUrl();
    if (mounted) {
      setState(() => _urlController.text = url);
    }
  }

  Future<void> _testAndSave() async {
    final url = _urlController.text.trim();
    if (url.isEmpty) {
      setState(() {
        _isSuccess = false;
        _statusMessage = 'Vui lòng nhập URL máy chủ.';
      });
      return;
    }

    setState(() {
      _testing = true;
      _statusMessage = null;
    });

    try {
      final ok = await widget.api.testHealth(url);
      if (ok) {
        await widget.api.setBaseUrl(url);
        if (!mounted) return;
        setState(() {
          _isSuccess = true;
          _statusMessage = 'Kết nối thành công (/actuator/health -> UP) và đã lưu cấu hình!';
        });
      } else {
        if (!mounted) return;
        setState(() {
          _isSuccess = false;
          _statusMessage = 'Máy chủ phản hồi nhưng trạng thái chưa UP.';
        });
      }
    } on MobileApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _isSuccess = false;
        _statusMessage = e.message;
      });
    } finally {
      if (mounted) setState(() => _testing = false);
    }
  }

  @override
  void dispose() {
    _urlController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Cài đặt kết nối')),
      body: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Text(
              'Địa chỉ Backend API (Spring Boot)',
              style: TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
            ),
            const SizedBox(height: 6),
            const Text(
              'Trên máy thật dùng IP LAN của máy tính (VD: http://192.168.1.10:8080). Trên Android Emulator dùng http://10.0.2.2:8080.',
              style: TextStyle(color: Colors.black54, fontSize: 13),
            ),
            const SizedBox(height: 16),
            TextField(
              controller: _urlController,
              keyboardType: TextInputType.url,
              decoration: const InputDecoration(
                labelText: 'Server URL',
                hintText: 'http://192.168.1.101:8080',
                border: OutlineInputBorder(),
                prefixIcon: Icon(Icons.link),
              ),
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 6,
              children: [
                ActionChip(
                  label: const Text('Wi-Fi LAN (192.168.1.101)'),
                  onPressed: () => setState(() => _urlController.text = 'http://192.168.1.101:8080'),
                ),
                ActionChip(
                  label: const Text('USB adb (127.0.0.1)'),
                  onPressed: () => setState(() => _urlController.text = 'http://127.0.0.1:8080'),
                ),
                ActionChip(
                  label: const Text('Emulator (10.0.2.2)'),
                  onPressed: () => setState(() => _urlController.text = 'http://10.0.2.2:8080'),
                ),
              ],
            ),
            const SizedBox(height: 16),
            FilledButton.icon(
              onPressed: _testing ? null : _testAndSave,
              icon: _testing
                  ? const SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
                    )
                  : const Icon(Icons.wifi_tethering),
              label: Text(_testing ? 'Đang kiểm tra...' : 'Test Connection & Lưu'),
            ),
            if (_statusMessage != null) ...[
              const SizedBox(height: 16),
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color: _isSuccess ? Colors.teal.shade50 : Colors.red.shade50,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: _isSuccess ? Colors.teal.shade200 : Colors.red.shade200),
                ),
                child: Text(
                  _statusMessage!,
                  style: TextStyle(color: _isSuccess ? Colors.teal.shade900 : Colors.red.shade900),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
