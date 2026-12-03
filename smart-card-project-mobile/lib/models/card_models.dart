class CardStatusResponse {
  final String cardUid;
  final String status;
  final int pinAttemptsRemaining;
  final int maxPinAttempts;
  final bool usable;
  final String? lockedAt;

  CardStatusResponse({
    required this.cardUid,
    required this.status,
    required this.pinAttemptsRemaining,
    required this.maxPinAttempts,
    required this.usable,
    this.lockedAt,
  });

  factory CardStatusResponse.fromJson(Map<String, dynamic> json) {
    return CardStatusResponse(
      cardUid: json['cardUid'] as String,
      status: json['status'] as String,
      pinAttemptsRemaining: (json['pinAttemptsRemaining'] as num).toInt(),
      maxPinAttempts: (json['maxPinAttempts'] as num).toInt(),
      usable: json['usable'] as bool,
      lockedAt: json['lockedAt'] as String?,
    );
  }
}

class CardProfile {
  final String readerCode;
  final String fullName;
  final String dateOfBirth;
  final String studentId;
  final String email;

  CardProfile({
    required this.readerCode,
    required this.fullName,
    required this.dateOfBirth,
    required this.studentId,
    required this.email,
  });

  factory CardProfile.fromJson(Map<String, dynamic> json) {
    return CardProfile(
      readerCode: json['readerCode'] as String,
      fullName: json['fullName'] as String,
      dateOfBirth: json['dateOfBirth'] as String,
      studentId: json['studentId'] as String,
      email: json['email'] as String,
    );
  }
}

class VerifyPinResponse {
  final String cardUid;
  final String status;
  final int pinAttemptsRemaining;
  final int maxPinAttempts;
  final CardProfile profile;
  final String? avatarBase64;
  final String? avatarContentType;
  final String? updatedAt;

  VerifyPinResponse({
    required this.cardUid,
    required this.status,
    required this.pinAttemptsRemaining,
    required this.maxPinAttempts,
    required this.profile,
    this.avatarBase64,
    this.avatarContentType,
    this.updatedAt,
  });

  factory VerifyPinResponse.fromJson(Map<String, dynamic> json) {
    return VerifyPinResponse(
      cardUid: json['cardUid'] as String,
      status: json['status'] as String,
      pinAttemptsRemaining: (json['pinAttemptsRemaining'] as num).toInt(),
      maxPinAttempts: (json['maxPinAttempts'] as num).toInt(),
      profile: CardProfile.fromJson(json['profile'] as Map<String, dynamic>),
      avatarBase64: json['avatarBase64'] as String?,
      avatarContentType: json['avatarContentType'] as String?,
      updatedAt: json['updatedAt'] as String?,
    );
  }
}

class MobileApiException implements Exception {
  final int status;
  final String code;
  final String message;
  final int? remainingAttempts;

  MobileApiException({
    required this.status,
    required this.code,
    required this.message,
    this.remainingAttempts,
  });

  @override
  String toString() => message;
}

class BookItem {
  final String id;
  final String bookCode;
  final String title;
  final String author;
  final String category;
  final int totalQuantity;
  final int availableQuantity;
  final String status;

  BookItem({
    required this.id,
    required this.bookCode,
    required this.title,
    required this.author,
    required this.category,
    required this.totalQuantity,
    required this.availableQuantity,
    required this.status,
  });

  factory BookItem.fromJson(Map<String, dynamic> json) {
    return BookItem(
      id: json['id'] as String,
      bookCode: json['bookCode'] as String,
      title: json['title'] as String,
      author: json['author'] as String,
      category: json['category'] as String,
      totalQuantity: (json['totalQuantity'] as num).toInt(),
      availableQuantity: (json['availableQuantity'] as num).toInt(),
      status: json['status'] as String,
    );
  }
}

class BorrowRecordItem {
  final String id;
  final String cardUid;
  final String bookCode;
  final String bookTitle;
  final String bookAuthor;
  final String status;
  final String borrowedAt;
  final String dueDate;
  final String? returnedAt;
  final int renewalCount;
  final int maxRenewals;
  final int overdueDays;
  final double fineAmount;
  final String fineStatus;
  final bool signatureVerified;

  BorrowRecordItem({
    required this.id,
    required this.cardUid,
    required this.bookCode,
    required this.bookTitle,
    required this.bookAuthor,
    required this.status,
    required this.borrowedAt,
    required this.dueDate,
    this.returnedAt,
    required this.renewalCount,
    required this.maxRenewals,
    required this.overdueDays,
    required this.fineAmount,
    required this.fineStatus,
    required this.signatureVerified,
  });

  factory BorrowRecordItem.fromJson(Map<String, dynamic> json) {
    return BorrowRecordItem(
      id: json['id'] as String,
      cardUid: json['cardUid'] as String,
      bookCode: json['bookCode'] as String,
      bookTitle: json['bookTitle'] as String,
      bookAuthor: json['bookAuthor'] as String,
      status: json['status'] as String,
      borrowedAt: json['borrowedAt'] as String,
      dueDate: json['dueDate'] as String,
      returnedAt: json['returnedAt'] as String?,
      renewalCount: (json['renewalCount'] as num).toInt(),
      maxRenewals: (json['maxRenewals'] as num).toInt(),
      overdueDays: (json['overdueDays'] as num).toInt(),
      fineAmount: (json['fineAmount'] as num).toDouble(),
      fineStatus: json['fineStatus'] as String,
      signatureVerified: json['signatureVerified'] as bool,
    );
  }
}

class LoanTransactionResult {
  final BorrowRecordItem loan;
  final String rsaAlgorithm;
  final String? publicKeyFingerprint;
  final bool signatureVerified;

  LoanTransactionResult({
    required this.loan,
    required this.rsaAlgorithm,
    this.publicKeyFingerprint,
    required this.signatureVerified,
  });

  factory LoanTransactionResult.fromJson(Map<String, dynamic> json) {
    return LoanTransactionResult(
      loan: BorrowRecordItem.fromJson(json['loan'] as Map<String, dynamic>),
      rsaAlgorithm: json['rsaAlgorithm'] as String,
      publicKeyFingerprint: json['publicKeyFingerprint'] as String?,
      signatureVerified: json['signatureVerified'] as bool,
    );
  }
}
