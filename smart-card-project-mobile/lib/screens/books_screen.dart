import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';

class BooksScreen extends StatefulWidget {
  final MobileCardApi api;
  final String cardUid;

  const BooksScreen({super.key, required this.api, required this.cardUid});

  @override
  State<BooksScreen> createState() => _BooksScreenState();
}

class _BooksScreenState extends State<BooksScreen> {
  final _searchController = TextEditingController();
  List<BookItem> _books = [];
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadBooks();
  }

  Future<void> _loadBooks() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await widget.api.listBooks(keyword: _searchController.text);
      if (mounted) setState(() => _books = list);
    } on MobileApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _borrowBook(BookItem book) async {
    final pinController = TextEditingController();
    final confirmedPin = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text('Mượn: ${book.title}'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Mã sách: ${book.bookCode}\nCòn lại: ${book.availableQuantity}/${book.totalQuantity}'),
            const SizedBox(height: 12),
            const Text('Nhập PIN 6 số để thẻ ký RSA-2048 xác thực giao dịch:', style: TextStyle(fontSize: 12)),
            const SizedBox(height: 8),
            TextField(
              controller: pinController,
              obscureText: true,
              keyboardType: TextInputType.number,
              maxLength: 6,
              decoration: const InputDecoration(labelText: 'Mã PIN (6 số)', border: OutlineInputBorder()),
            ),
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Hủy')),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, pinController.text.trim()),
            child: const Text('Xác thực & Ký RSA'),
          ),
        ],
      ),
    );
    pinController.dispose();

    if (confirmedPin == null || !RegExp(r'^\d{6}$').hasMatch(confirmedPin)) {
      if (confirmedPin != null && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Mã PIN phải gồm đúng 6 chữ số.')),
        );
      }
      return;
    }

    try {
      final res = await widget.api.borrowBook(
        cardUid: widget.cardUid,
        bookCode: book.bookCode,
        pin: confirmedPin,
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            'Mượn "${book.title}" thành công! RSA Verified (${res.rsaAlgorithm})',
          ),
        ),
      );
      await _loadBooks();
    } on MobileApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(backgroundColor: Colors.red.shade700, content: Text(e.message)),
      );
    }
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Danh mục Sách Thư viện')),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: _searchController,
                    decoration: const InputDecoration(
                      labelText: 'Tìm mã sách, tên sách, tác giả...',
                      border: OutlineInputBorder(),
                      prefixIcon: Icon(Icons.search),
                    ),
                    onSubmitted: (_) => _loadBooks(),
                  ),
                ),
                const SizedBox(width: 8),
                IconButton.filled(onPressed: _loadBooks, icon: const Icon(Icons.refresh)),
              ],
            ),
          ),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14),
              child: Text(_error!, style: TextStyle(color: Colors.red.shade700)),
            ),
          Expanded(
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : _books.isEmpty
                    ? const Center(child: Text('Chưa có sách nào trong thư viện.'))
                    : ListView.separated(
                        padding: const EdgeInsets.fromLTRB(14, 0, 14, 20),
                        itemCount: _books.length,
                        separatorBuilder: (_, _) => const SizedBox(height: 10),
                        itemBuilder: (_, idx) {
                          final b = _books[idx];
                          final canBorrow = b.status == 'AVAILABLE' && b.availableQuantity > 0;
                          return Card(
                            child: ListTile(
                              title: Text(b.title, style: const TextStyle(fontWeight: FontWeight.w600)),
                              subtitle: Text(
                                '${b.bookCode} • ${b.author} (${b.category})\nCòn: ${b.availableQuantity}/${b.totalQuantity} • ${b.status}',
                              ),
                              isThreeLine: true,
                              trailing: FilledButton(
                                onPressed: canBorrow ? () => _borrowBook(b) : null,
                                child: const Text('Mượn'),
                              ),
                            ),
                          );
                        },
                      ),
          ),
        ],
      ),
    );
  }
}
