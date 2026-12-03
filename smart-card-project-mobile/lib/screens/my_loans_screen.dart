import 'package:flutter/material.dart';
import '../models/card_models.dart';
import '../services/mobile_card_api.dart';

class MyLoansScreen extends StatefulWidget {
  final MobileCardApi api;
  final String cardUid;

  const MyLoansScreen({super.key, required this.api, required this.cardUid});

  @override
  State<MyLoansScreen> createState() => _MyLoansScreenState();
}

class _MyLoansScreenState extends State<MyLoansScreen> {
  List<BorrowRecordItem> _loans = [];
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadLoans();
  }

  Future<void> _loadLoans() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final list = await widget.api.getMyLoans(widget.cardUid);
      if (mounted) setState(() => _loans = list);
    } on MobileApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _runPinLoanAction(BorrowRecordItem loan, String action) async {
    final pinController = TextEditingController();
    final pin = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(action == 'RETURN' ? 'Trả sách: ${loan.bookTitle}' : 'Gia hạn: ${loan.bookTitle}'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('Nhập mã PIN 6 số để thẻ ký số RSA-2048 xác thực giao dịch:'),
            const SizedBox(height: 10),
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
            child: const Text('Xác nhận'),
          ),
        ],
      ),
    );
    pinController.dispose();

    if (pin == null || !RegExp(r'^\d{6}$').hasMatch(pin)) return;

    try {
      final res = action == 'RETURN'
          ? await widget.api.returnBook(loanId: loan.id, cardUid: widget.cardUid, pin: pin)
          : await widget.api.renewLoan(loanId: loan.id, cardUid: widget.cardUid, pin: pin);
      if (!mounted) return;
      final fineMsg = res.loan.fineAmount > 0 ? ' (Phạt quá hạn: ${res.loan.fineAmount.toStringAsFixed(0)}đ)' : '';
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            '${action == 'RETURN' ? 'Trả sách' : 'Gia hạn'} thành công! RSA Verified$fineMsg',
          ),
        ),
      );
      await _loadLoans();
    } on MobileApiException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(backgroundColor: Colors.red.shade700, content: Text(e.message)),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Sách đang mượn & Phí phạt'),
        actions: [
          IconButton(onPressed: _loadLoans, icon: const Icon(Icons.refresh)),
        ],
      ),
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : _error != null
              ? Center(child: Text(_error!, style: TextStyle(color: Colors.red.shade700)))
              : _loans.isEmpty
                  ? const Center(child: Text('Bạn chưa có giao dịch mượn sách nào.'))
                  : ListView.separated(
                      padding: const EdgeInsets.all(14),
                      itemCount: _loans.length,
                      separatorBuilder: (_, _) => const SizedBox(height: 10),
                      itemBuilder: (_, idx) {
                        final l = _loans[idx];
                        final isBorrowed = l.status == 'BORROWED';
                        final dueShort = l.dueDate.length >= 10 ? l.dueDate.substring(0, 10) : l.dueDate;
                        return Card(
                          child: Padding(
                            padding: const EdgeInsets.all(14),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                                  children: [
                                    Expanded(
                                      child: Text(
                                        '${l.bookTitle} (${l.bookCode})',
                                        style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 15),
                                      ),
                                    ),
                                    Chip(
                                      label: Text(l.status, style: const TextStyle(fontSize: 11)),
                                      backgroundColor: isBorrowed ? Colors.blue.shade50 : Colors.teal.shade50,
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 6),
                                Text('Hạn trả: $dueShort • Gia hạn: ${l.renewalCount}/${l.maxRenewals}'),
                                if (l.fineAmount > 0) ...[
                                  const SizedBox(height: 4),
                                  Text(
                                    'Phí phạt quá hạn (${l.overdueDays} ngày): ${l.fineAmount.toStringAsFixed(0)} đ (${l.fineStatus})',
                                    style: TextStyle(color: Colors.red.shade700, fontWeight: FontWeight.w600),
                                  ),
                                ],
                                if (isBorrowed) ...[
                                  const SizedBox(height: 10),
                                  Row(
                                    children: [
                                      OutlinedButton(
                                        onPressed: () => _runPinLoanAction(l, 'RENEW'),
                                        child: const Text('Gia hạn'),
                                      ),
                                      const SizedBox(width: 8),
                                      FilledButton(
                                        onPressed: () => _runPinLoanAction(l, 'RETURN'),
                                        child: const Text('Trả sách'),
                                      ),
                                    ],
                                  ),
                                ],
                              ],
                            ),
                          ),
                        );
                      },
                    ),
    );
  }
}
