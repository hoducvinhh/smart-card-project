import 'dart:convert';
import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';
import 'books_screen.dart';
import 'change_pin_screen.dart';
import 'edit_profile_screen.dart';
import 'my_loans_screen.dart';

class ProfileScreen extends StatefulWidget {
  final MobileCardApi api;
  final VerifyPinResponse initialData;
  final String verifiedPin;

  const ProfileScreen({
    super.key,
    required this.api,
    required this.initialData,
    required this.verifiedPin,
  });

  @override
  State<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends State<ProfileScreen> {
  late VerifyPinResponse _data;
  late String _currentPin;

  @override
  void initState() {
    super.initState();
    _data = widget.initialData;
    _currentPin = widget.verifiedPin;
  }

  Future<void> _openEdit() async {
    final updated = await Navigator.of(context).push<VerifyPinResponse>(
      MaterialPageRoute(
        builder: (_) => EditProfileScreen(
          api: widget.api,
          cardData: _data,
          verifiedPin: _currentPin,
        ),
      ),
    );
    if (updated != null && mounted) {
      setState(() => _data = updated);
    }
  }

  Future<void> _openChangePin() async {
    final newPin = await Navigator.of(context).push<String>(
      MaterialPageRoute(
        builder: (_) => ChangePinScreen(api: widget.api, cardUid: _data.cardUid),
      ),
    );
    if (newPin != null && mounted) {
      setState(() => _currentPin = newPin);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = _data.profile;
    final avatarBytes = _data.avatarBase64 != null ? base64Decode(_data.avatarBase64!) : null;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Hồ sơ Thẻ Thư viện'),
        actions: [
          IconButton(
            tooltip: 'Đóng thẻ',
            icon: const Icon(Icons.logout),
            onPressed: () => Navigator.of(context).pop(),
          ),
        ],
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Card(
              elevation: 1,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: Padding(
                padding: const EdgeInsets.all(20),
                child: Column(
                  children: [
                    CircleAvatar(
                      radius: 48,
                      backgroundColor: Colors.teal.shade50,
                      backgroundImage: avatarBytes != null ? MemoryImage(avatarBytes) : null,
                      child: avatarBytes == null
                          ? const Icon(Icons.person, size: 48, color: Colors.teal)
                          : null,
                    ),
                    const SizedBox(height: 12),
                    Text(
                      p.fullName,
                      style: const TextStyle(fontSize: 20, fontWeight: FontWeight.bold),
                      textAlign: TextAlign.center,
                    ),
                    const SizedBox(height: 4),
                    Chip(
                      label: Text('${_data.cardUid} • ${_data.status}'),
                      backgroundColor: Colors.teal.shade50,
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 16),
            Card(
              elevation: 1,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: Column(
                children: [
                  _infoTile(Icons.badge_outlined, 'Mã độc giả', p.readerCode),
                  const Divider(height: 1),
                  _infoTile(Icons.school_outlined, 'Mã sinh viên', p.studentId),
                  const Divider(height: 1),
                  _infoTile(Icons.cake_outlined, 'Ngày sinh', p.dateOfBirth),
                  const Divider(height: 1),
                  _infoTile(Icons.email_outlined, 'Email', p.email),
                ],
              ),
            ),
            const SizedBox(height: 20),
            FilledButton.icon(
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute(builder: (_) => BooksScreen(api: widget.api, cardUid: _data.cardUid)),
              ),
              icon: const Icon(Icons.menu_book),
              label: const Text('Mượn sách (Danh mục thư viện)'),
            ),
            const SizedBox(height: 10),
            FilledButton.tonalIcon(
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute(builder: (_) => MyLoansScreen(api: widget.api, cardUid: _data.cardUid)),
              ),
              icon: const Icon(Icons.receipt_long),
              label: const Text('Sách đang mượn, Gia hạn & Phí phạt'),
            ),
            const SizedBox(height: 10),
            OutlinedButton.icon(
              onPressed: _openEdit,
              icon: const Icon(Icons.edit),
              label: const Text('Cập nhật thông tin & ảnh'),
            ),
            const SizedBox(height: 10),
            OutlinedButton.icon(
              onPressed: _openChangePin,
              icon: const Icon(Icons.pin),
              label: const Text('Đổi mã PIN thẻ'),
            ),
          ],
        ),
      ),
    );
  }

  Widget _infoTile(IconData icon, String label, String value) {
    return ListTile(
      leading: Icon(icon, color: Colors.teal),
      title: Text(label, style: const TextStyle(fontSize: 12, color: Colors.black54)),
      subtitle: Text(value, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: Colors.black87)),
    );
  }
}
