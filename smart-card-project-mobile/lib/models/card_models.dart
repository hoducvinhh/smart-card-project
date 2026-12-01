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
