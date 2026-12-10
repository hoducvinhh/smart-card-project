import 'package:dio/dio.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/card_models.dart';

class MobileCardApi {
  static const String _baseUrlKey = 'smartcard_server_url';
  static const String _lastCardUidKey = 'smartcard_last_uid';
  static const String defaultBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'http://192.168.1.101:8080',
  );

  final Dio _dio = Dio(
    BaseOptions(
      connectTimeout: const Duration(seconds: 8),
      receiveTimeout: const Duration(seconds: 15),
      headers: {'Content-Type': 'application/json'},
    ),
  );

  Future<String> getBaseUrl() async {
    final prefs = await SharedPreferences.getInstance();
    return prefs.getString(_baseUrlKey) ?? defaultBaseUrl;
  }

  Future<void> setBaseUrl(String url) async {
    final normalized = url.trim().replaceAll(RegExp(r'/+$'), '');
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_baseUrlKey, normalized);
  }

  Future<String?> getLastCardUid() async {
    final prefs = await SharedPreferences.getInstance();
    return prefs.getString(_lastCardUidKey);
  }

  Future<void> setLastCardUid(String uid) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_lastCardUidKey, uid.trim());
  }

  Future<bool> testHealth([String? overrideUrl]) async {
    final baseUrl = (overrideUrl ?? await getBaseUrl()).trim().replaceAll(RegExp(r'/+$'), '');
    try {
      final res = await _dio.get<Map<String, dynamic>>('$baseUrl/actuator/health');
      return res.statusCode == 200 && res.data?['status'] == 'UP';
    } on DioException catch (e) {
      throw _mapDioException(e);
    }
  }

  Future<CardStatusResponse> getCardStatus(String cardUid) async {
    final baseUrl = await getBaseUrl();
    final encoded = Uri.encodeComponent(cardUid.trim());
    try {
      final res = await _dio.get<Map<String, dynamic>>('$baseUrl/api/v1/mobile/cards/$encoded/status');
      return CardStatusResponse.fromJson(res.data!);
    } on DioException catch (e) {
      throw _mapDioException(e);
    }
  }

  Future<VerifyPinResponse> verifyPin(String cardUid, String pin) async {
    final baseUrl = await getBaseUrl();
    final encoded = Uri.encodeComponent(cardUid.trim());
    try {
      final res = await _dio.post<Map<String, dynamic>>(
        '$baseUrl/api/v1/mobile/cards/$encoded/verify-pin',
        data: {'pin': pin},
      );
      await setLastCardUid(cardUid);
      return VerifyPinResponse.fromJson(res.data!);
    } on DioException catch (e) {
      throw _mapDioException(e);
    }
  }

  Future<VerifyPinResponse> updateProfile({
    required String cardUid,
    required String pin,
    required String fullName,
    required String dateOfBirth,
    required String studentId,
    required String email,
    String? avatarBase64,
    String? avatarContentType,
    bool removeAvatar = false,
  }) async {
    final baseUrl = await getBaseUrl();
    final encoded = Uri.encodeComponent(cardUid.trim());
    try {
      final res = await _dio.put<Map<String, dynamic>>(
        '$baseUrl/api/v1/mobile/cards/$encoded/profile',
        data: {
          'pin': pin,
          'fullName': fullName,
          'dateOfBirth': dateOfBirth,
          'studentId': studentId,
          'email': email,
          'avatarBase64': avatarBase64,
          'avatarContentType': avatarContentType,
          'removeAvatar': removeAvatar,
        },
      );
      return VerifyPinResponse.fromJson(res.data!);
    } on DioException catch (e) {
      throw _mapDioException(e);
    }
  }

  Future<CardStatusResponse> changePin({
    required String cardUid,
    required String oldPin,
    required String newPin,
  }) async {
    final baseUrl = await getBaseUrl();
    final encoded = Uri.encodeComponent(cardUid.trim());
    try {
      final res = await _dio.put<Map<String, dynamic>>(
        '$baseUrl/api/v1/mobile/cards/$encoded/change-pin',
        data: {'oldPin': oldPin, 'newPin': newPin},
      );
      return CardStatusResponse.fromJson(res.data!);
    } on DioException catch (e) {
      throw _mapDioException(e);
    }
  }

  MobileApiException _mapDioException(DioException e) {
    final data = e.response?.data;
    if (data is Map<String, dynamic>) {
      return MobileApiException(
        status: (data['status'] as num?)?.toInt() ?? e.response?.statusCode ?? 500,
        code: (data['code'] as String?) ?? 'API_ERROR',
        message: (data['message'] as String?) ?? 'Lỗi kết nối máy chủ',
        remainingAttempts: (data['remainingAttempts'] as num?)?.toInt(),
      );
    }
    return MobileApiException(
      status: e.response?.statusCode ?? 0,
      code: 'NETWORK_ERROR',
      message: 'Không thể kết nối tới ${e.requestOptions.uri} (${e.type.name}). Hãy kiểm tra URL trong Cài đặt kết nối.',
    );
  }
}
