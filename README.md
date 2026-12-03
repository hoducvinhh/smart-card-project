# Smart Card Library Management System

Hệ thống quản lý thẻ thư viện thông minh gồm 3 phân hệ hoàn chỉnh:
- **Backend (`smart-card-project-be`)**: Java 21 + Spring Boot 4.2 + jCardSim 3.0.6.0 + PostgreSQL 16 + Flyway + AES-256-GCM / PBKDF2WithHmacSHA256 + **RSA-2048 (`SHA256withRSA`)** ký số giao dịch trên thẻ ảo.
- **Web Admin & Trạm Demo Thẻ ảo (`smart-card-project-fe`)**: Next.js 16 (App Router, TypeScript, Tailwind CSS) gồm Quản lý thẻ, **Quản lý Sách (`/books`)**, **Mượn / Trả / Gia hạn & Phí phạt (`/loans`)**, và **Trạm Demo Thẻ Thông Minh Ảo trên máy tính (`/terminal`)** có bảng theo dõi APDU Hex & Chữ ký RSA trực tiếp.
- **Mobile User (`smart-card-project-mobile`)**: Flutter app dành cho Chủ thẻ/Độc giả (xác thực PIN 6 số, xem & cập nhật hồ sơ/ảnh AES, đổi PIN, **xem danh mục sách, mượn/gia hạn/trả sách ký RSA và xem phí phạt quá hạn**).

---

## Cấu trúc thư mục

```text
smart-card-project/
├── .env.example                    # Mẫu biến môi trường (copy thành .env trước khi chạy)
├── .gitignore
├── docker-compose.yml              # Docker Compose: postgres + backend + frontend
├── README.md
├── smart-card-project-be/          # Backend Spring Boot + JavaCard Applet + jCardSim
│   ├── Dockerfile
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd
│   └── src/
│       ├── main/java/smart/card/smart_card_project/
│       │   ├── config/             # AppProperties, AdminBootstrapRunner
│       │   ├── controller/         # AdminAuthController, AdminCardController, AdminAuditLogController, MobileCardController
│       │   ├── crypto/             # AesPinCryptoService, PinHashService
│       │   ├── dto/                # Request/Response records
│       │   ├── entity/             # Admin, SmartCard, CardAuditLog
│       │   ├── exception/          # ApiException, GlobalExceptionHandler
│       │   ├── repository/         # Spring Data JPA repositories
│       │   ├── security/           # JwtService, JwtAuthenticationFilter, SecurityConfig
│       │   ├── service/            # AdminAuthService, AdminCardService, MobileCardService, AuditLogService
│       │   └── smartcard/          # LibraryCardApplet, JCardSimCardManager, JCardSimDemoMain
│       ├── main/resources/
│       │   ├── application.properties
│       │   └── db/migration/V1__init_schema.sql
│       └── test/
│           ├── resources/application.properties   # Cấu hình H2 cho test độc lập
│           └── java/.../           # LibraryCardAppletTest, AesPinCryptoServiceTest, AdminAndMobileFlowIntegrationTest
├── smart-card-project-fe/          # Web Admin Next.js (TypeScript + Tailwind CSS)
│   ├── Dockerfile
│   └── src/app/                    # /login, /, /cards/new, /cards/[uid], /audit-logs, /api/[...path]
└── smart-card-project-mobile/      # Mobile User Flutter App (Android / iOS / Web)
    └── lib/                        # PinVerifyScreen, ProfileScreen, EditProfileScreen, ChangePinScreen, ConnectionSettingsScreen
```

---

## Yêu cầu môi trường

- **JDK 21+** (cho Backend & jCardSim)
- **Node.js 22+** / npm (nếu chạy Web Admin cục bộ ngoài Docker)
- **Flutter SDK 3.x+** (cho Mobile User App)
- **Docker Desktop** (khuyên dùng để chạy nhanh `postgres + backend + frontend`) hoặc PostgreSQL 16 cục bộ

---

## Cách 1: Chạy thử ngay trên thẻ ảo jCardSim (Không cần Database)

```powershell
cd smart-card-project-be
# Chạy demo cài LibraryCardApplet (AID A00000006203010C0101) lên thẻ ảo và chạy chuỗi APDU ISO 7816-4
.\mvnw.cmd compile exec:java "-Dexec.mainClass=smart.card.smart_card_project.smartcard.JCardSimDemoMain"

# Chạy toàn bộ test Backend (sử dụng H2 in-memory + jCardSim)
.\mvnw.cmd test
```

---

## Cách 2: Chạy trọn bộ Web + Backend + PostgreSQL bằng Docker Compose

### Bước 1: Tạo file `.env` từ `.env.example`

```powershell
Copy-Item .env.example .env
```

Sinh 2 khóa ngẫu nhiên Base64 256-bit (32 bytes) cho `APP_JWT_SECRET` và `APP_ADMIN_MASTER_KEY` rồi điền vào `.env` cùng mật khẩu DB/Admin:
```powershell
[Convert]::ToBase64String((System.Security.Cryptography.RandomNumberGenerator::GetBytes(32)))
```
*(Trên Linux/macOS dùng `openssl rand -base64 32`.)*

### Bước 2: Build và khởi động 3 container (`postgres`, `backend`, `frontend`)

```bash
docker compose up -d --build
```

Kiểm tra trạng thái:
- Backend Healthcheck: `http://localhost:8080/actuator/health` → `{"status":"UP"}`
- Web Admin Portal: `http://localhost:3000` (đăng nhập bằng `APP_DEFAULT_ADMIN_USERNAME` / `APP_DEFAULT_ADMIN_PASSWORD` trong `.env`)

---

## Cách 3: Chạy từng phân hệ cục bộ (Development)

### 1. PostgreSQL + Backend (`smart-card-project-be`)
```powershell
docker compose up -d postgres
cd smart-card-project-be
.\mvnw.cmd spring-boot:run
```

### 2. Web Admin Next.js (`smart-card-project-fe`)
```powershell
cd smart-card-project-fe
npm install
npm run dev
```
Truy cập `http://localhost:3000` (mặc định proxy `/api/**` sang `http://localhost:8080`).

### 3. Mobile User Flutter (`smart-card-project-mobile`)
```powershell
cd smart-card-project-mobile
flutter pub get
flutter run
```
- Trên **Android Emulator**, giữ URL mặc định `http://10.0.2.2:8080`.
- Trên **điện thoại thật**, mở biểu tượng **Cài đặt** (góc phải trên), nhập `http://<IP_LAN_MAY_TINH>:8080` và bấm **Test Connection & Lưu**.

---

## Kiểm thử tự động (Automated Tests)

| Phân hệ | Lệnh kiểm tra |
| --- | --- |
| **Backend + jCardSim** | `cd smart-card-project-be && .\mvnw.cmd test` |
| **Frontend Next.js** | `cd smart-card-project-fe && npm run lint && npm run build` |
| **Mobile Flutter** | `cd smart-card-project-mobile && flutter analyze && flutter test` |

---

## Danh sách API Endpoints

### Admin APIs (`/api/v1/admin/**`, yêu cầu `Bearer <JWT>` trừ `/login`)
- `POST /api/v1/admin/auth/login` — Đăng nhập Admin
- `GET /api/v1/admin/cards/stats` — Thống kê số lượng thẻ (`total`, `active`, `locked`, `disabled`)
- `GET /api/v1/admin/cards` — Danh sách thẻ phân trang, tìm kiếm, lọc trạng thái & `includeDeleted`
- `POST /api/v1/admin/cards` — Phát hành thẻ mới + cài applet jCardSim + mã hóa AES-256-GCM
- `GET /api/v1/admin/cards/{cardUid}` — Xem chi tiết thẻ & giải mã hồ sơ bằng `admin_wrapped_dek`
- `PUT /api/v1/admin/cards/{cardUid}` — Cập nhật hồ sơ & ảnh chân dung chủ thẻ
- `DELETE /api/v1/admin/cards/{cardUid}` — Xóa mềm thẻ (`DISABLED`, bảo toàn dữ liệu)
- `POST /api/v1/admin/cards/{cardUid}/restore` — Khôi phục thẻ đã xóa mềm
- `POST /api/v1/admin/cards/{cardUid}/lock` — Khóa thẻ thủ công
- `POST /api/v1/admin/cards/{cardUid}/unblock` — Mở khóa thẻ & reset số lần thử PIN
- `POST /api/v1/admin/cards/{cardUid}/reset-pin` — Cấp lại PIN mới (giữ nguyên 100% thông tin & ảnh cũ)
- `GET /api/v1/admin/cards/{cardUid}/simulator` — Xem trạng thái thẻ ảo jCardSim & APDU hex
- `GET /api/v1/admin/audit-logs` — Tra cứu nhật ký thao tác hệ thống

### Mobile User APIs (`/api/v1/mobile/cards/**`)
- `GET /api/v1/mobile/cards/{cardUid}/status` — Kiểm tra trạng thái thẻ & lượt thử PIN còn lại
- `GET /api/v1/mobile/cards/{cardUid}/public-key` — Lấy RSA-2048 Public Key & fingerprint của thẻ
- `POST /api/v1/mobile/cards/{cardUid}/verify-pin` — Xác thực PIN (tự khóa sau 3 lần sai), giải mã hồ sơ & ảnh
- `PUT /api/v1/mobile/cards/{cardUid}/profile` — Xác thực PIN và cập nhật hồ sơ / ảnh cá nhân
- `PUT /api/v1/mobile/cards/{cardUid}/change-pin` — Đổi mã PIN và bọc lại `DEK` + re-encrypt EEPROM jCardSim
- `GET /api/v1/mobile/cards/{cardUid}/loans` — Xem lịch sử mượn trả, hạn trả và phí phạt của thẻ

### Book & RSA Loan APIs (`/api/v1/books/**`, `/api/v1/loans/**`, `/api/v1/admin/books/**`, `/api/v1/admin/loans/**`)
- `GET /api/v1/books` & `GET /api/v1/books/{bookCode}` — Tra cứu danh mục sách
- `POST /api/v1/admin/books`, `PUT /api/v1/admin/books/{bookCode}`, `DELETE /api/v1/admin/books/{bookCode}` — CRUD & lưu trữ sách (Admin)
- `POST /api/v1/loans/challenge` — Sinh challenge nonce chống replay trước khi ký RSA
- `POST /api/v1/loans/borrow` — Mượn sách (yêu cầu PIN + chữ ký RSA-2048 trên thẻ ảo)
- `POST /api/v1/loans/{loanId}/return` — Trả sách (yêu cầu PIN + chữ ký RSA-2048, tự động tính phí phạt quá hạn)
- `POST /api/v1/loans/{loanId}/renew` — Gia hạn thời gian mượn (yêu cầu PIN + chữ ký RSA-2048)
- `GET /api/v1/admin/loans` & `POST /api/v1/admin/loans/{loanId}/pay-fine` — Quản lý mượn trả & xác nhận thu phí phạt (Admin)
