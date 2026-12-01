import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import 'package:intl/intl.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';

class EditProfileScreen extends StatefulWidget {
  final MobileCardApi api;
  final VerifyPinResponse cardData;
  final String verifiedPin;

  const EditProfileScreen({
    super.key,
    required this.api,
    required this.cardData,
    required this.verifiedPin,
  });

  @override
  State<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends State<EditProfileScreen> {
  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _fullNameController;
  late final TextEditingController _dobController;
  late final TextEditingController _studentIdController;
  late final TextEditingController _emailController;
  late final TextEditingController _pinController;

  String? _newAvatarBase64;
  String? _newAvatarType;
  bool _removeAvatar = false;
  bool _saving = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    final p = widget.cardData.profile;
    _fullNameController = TextEditingController(text: p.fullName);
    _dobController = TextEditingController(text: p.dateOfBirth);
    _studentIdController = TextEditingController(text: p.studentId);
    _emailController = TextEditingController(text: p.email);
    _pinController = TextEditingController(text: widget.verifiedPin);
  }

  Future<void> _pickDate() async {
    final initial = DateTime.tryParse(_dobController.text) ?? DateTime(2003, 1, 1);
    final picked = await showDatePicker(
      context: context,
      initialDate: initial,
      firstDate: DateTime(1950),
      lastDate: DateTime.now().subtract(const Duration(days: 1)),
    );
    if (picked != null && mounted) {
      setState(() => _dobController.text = DateFormat('yyyy-MM-dd').format(picked));
    }
  }

  Future<void> _pickImage(ImageSource source) async {
    final picker = ImagePicker();
    final file = await picker.pickImage(source: source, maxWidth: 800, imageQuality: 85);
    if (file == null) return;
    final bytes = await file.readAsBytes();
    if (bytes.length > 512000) {
      if (!mounted) return;
      setState(() => _error = 'Ảnh vượt quá giới hạn 500 KB.');
      return;
    }
    final ext = file.path.toLowerCase();
    final contentType = ext.endsWith('.png')
        ? 'image/png'
        : ext.endsWith('.webp')
            ? 'image/webp'
            : 'image/jpeg';
    if (!mounted) return;
    setState(() {
      _error = null;
      _newAvatarBase64 = base64Encode(bytes);
      _newAvatarType = contentType;
      _removeAvatar = false;
    });
  }

  Future<void> _save() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _saving = true;
      _error = null;
    });

    try {
      final updated = await widget.api.updateProfile(
        cardUid: widget.cardData.cardUid,
        pin: _pinController.text.trim(),
        fullName: _fullNameController.text.trim(),
        dateOfBirth: _dobController.text.trim(),
        studentId: _studentIdController.text.trim(),
        email: _emailController.text.trim(),
        avatarBase64: _newAvatarBase64,
        avatarContentType: _newAvatarType,
        removeAvatar: _removeAvatar,
      );
      if (!mounted) return;
      Navigator.of(context).pop(updated);
    } on MobileApiException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  void dispose() {
    _fullNameController.dispose();
    _dobController.dispose();
    _studentIdController.dispose();
    _emailController.dispose();
    _pinController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final previewBase64 = _removeAvatar ? null : (_newAvatarBase64 ?? widget.cardData.avatarBase64);

    return Scaffold(
      appBar: AppBar(title: const Text('Cập nhật thông tin cá nhân')),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Form(
          key: _formKey,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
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
              Center(
                child: Column(
                  children: [
                    CircleAvatar(
                      radius: 48,
                      backgroundColor: Colors.teal.shade50,
                      backgroundImage: previewBase64 != null ? MemoryImage(base64Decode(previewBase64)) : null,
                      child: previewBase64 == null
                          ? const Icon(Icons.person, size: 48, color: Colors.teal)
                          : null,
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      children: [
                        OutlinedButton.icon(
                          onPressed: () => _pickImage(ImageSource.gallery),
                          icon: const Icon(Icons.photo_library, size: 18),
                          label: const Text('Thư viện'),
                        ),
                        OutlinedButton.icon(
                          onPressed: () => _pickImage(ImageSource.camera),
                          icon: const Icon(Icons.camera_alt, size: 18),
                          label: const Text('Camera'),
                        ),
                        if (previewBase64 != null)
                          TextButton(
                            onPressed: () => setState(() {
                              _newAvatarBase64 = null;
                              _newAvatarType = null;
                              _removeAvatar = true;
                            }),
                            child: const Text('Xóa ảnh'),
                          ),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),
              TextFormField(
                controller: _fullNameController,
                decoration: const InputDecoration(labelText: 'Họ và tên', border: OutlineInputBorder()),
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Bắt buộc' : null,
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _dobController,
                readOnly: true,
                onTap: _pickDate,
                decoration: const InputDecoration(
                  labelText: 'Ngày sinh (yyyy-MM-dd)',
                  border: OutlineInputBorder(),
                  suffixIcon: Icon(Icons.calendar_today),
                ),
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Bắt buộc' : null,
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _studentIdController,
                decoration: const InputDecoration(labelText: 'Mã sinh viên', border: OutlineInputBorder()),
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Bắt buộc' : null,
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _emailController,
                keyboardType: TextInputType.emailAddress,
                decoration: const InputDecoration(labelText: 'Email', border: OutlineInputBorder()),
                validator: (v) => (v == null || !v.contains('@')) ? 'Email không hợp lệ' : null,
              ),
              const SizedBox(height: 12),
              TextFormField(
                controller: _pinController,
                obscureText: true,
                keyboardType: TextInputType.number,
                maxLength: 6,
                decoration: const InputDecoration(
                  labelText: 'Xác nhận mã PIN để mã hóa AES',
                  border: OutlineInputBorder(),
                ),
                validator: (v) => (v == null || !RegExp(r'^\d{6}$').hasMatch(v.trim()))
                    ? 'Nhập đúng 6 chữ số'
                    : null,
              ),
              const SizedBox(height: 16),
              FilledButton.icon(
                onPressed: _saving ? null : _save,
                icon: const Icon(Icons.save),
                label: Text(_saving ? 'Đang mã hóa & lưu...' : 'Lưu thông tin'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
