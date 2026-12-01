# Smart Card Library Management System

Hệ thống quản lý thẻ thư viện thông minh (Java 21 + Spring Boot 4.2 + jCardSim 3.0.6 + PostgreSQL 16), mô phỏng đầy đủ thẻ thông minh JavaCard 3.0.x trên thẻ ảo **jCardSim** kết hợp mã hóa dữ liệu chủ thẻ trên server và trên EEPROM thẻ ảo.

## Kiến trúc & Công nghệ chính

- **JavaCard Applet & Virtual Card (`jCardSim 3.0.6.0`)**:
  - `LibraryCardApplet` (AID `A00000006203010C0101`): chạy trên thẻ ảo `CardSimulator` và `CardTerminalSimulator` (`javax.smartcardio`).
  - Xác thực mã PIN bằng `OwnerPIN` với bộ đếm số lần thử (mặc định 3 lần) và tự động khóa thẻ (`SW=6983`) khi nhập sai quá số lần quy định.
  - Dẫn xuất khóa AES-128 từ PIN bằng SHA-256 (`ALG_SHA_256`) và mã hóa/giải mã dữ liệu EEPROM trên thẻ bằng `ALG_AES_BLOCK_128_CBC_NOPAD`.
  - Hỗ trợ đổi PIN (`INS_CHANGE_PIN`) có tự động mã hóa lại dữ liệu EEPROM theo khóa mới, và mở khóa/reset PIN bởi Admin (`INS_UNBLOCK_PIN`).
- **Backend (`Spring Boot 4.2.0` - `smart-card-project-be`)**:
  - **Mã hóa dữ liệu (`AesPinCryptoService`, `PinHashService`)**:
    - Hash PIN bằng `PBKDF2WithHmacSHA256` (100,000 iterations, salt 16 bytes).
    - Mỗi thẻ có một Data Encryption Key (DEK) AES-256 riêng để mã hóa thông tin cá nhân & ảnh đại diện (`AES/GCM/NoPadding`, IV 12 bytes, tag 128-bit).
    - DEK được wrap hai lớp: bằng KEK dẫn xuất từ PIN (`PBKDF2WithHmacSHA256`) và bằng `APP_ADMIN_MASTER_KEY` để Admin khôi phục dữ liệu khi reset PIN.
  - **Cơ sở dữ liệu**: PostgreSQL 16 quản lý migration bằng Flyway (`V1__init_schema.sql`) gồm 3 bảng: `admins`, `smart_cards`, `card_audit_logs`.
  - **Bảo mật**: Spring Security + JWT (`jjwt 0.12.6`) cho cổng Admin, tự động tạo tài khoản Admin mặc định qua `AdminBootstrapRunner`.

## Cấu trúc thư mục

```text
smart-card-project/
├── .env.example                    # Mẫu biến môi trường (copy thành .env trước khi chạy backend)
├── .gitignore
├── docker-compose.yml              # Cấu hình Docker Compose (PostgreSQL 16 + backend + frontend)
├── README.md
├── smart-card-project-be/          # Backend Spring Boot + JavaCard Applet + jCardSim
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd             # Maven Wrapper
│   └── src/
│       ├── main/java/smart/card/smart_card_project/
│       │   ├── config/             # AppProperties, AdminBootstrapRunner
│       │   ├── controller/         # AdminAuthController, AdminAuditLogController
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
│       └── test/java/smart/card/smart_card_project/
│           ├── SmartCardProjectApplicationTests.java
│           └── smartcard/LibraryCardAppletTest.java
├── smart-card-project-fe/          # Thư mục dành cho Frontend Web (chưa khởi tạo mã nguồn)
└── smart-card-project-mobile/      # Thư mục dành cho Mobile App (chưa khởi tạo mã nguồn)
```

---

## Yêu cầu môi trường

- **Java Development Kit (JDK) 21** trở lên (`java -version`).
- **PostgreSQL 16** (hoặc **Docker Desktop** để chạy PostgreSQL bằng container) — chỉ cần khi chạy toàn bộ Spring Boot Backend.
- Không cần cài Maven riêng vì dự án đã kèm **Maven Wrapper** (`mvnw.cmd` trên Windows / `./mvnw` trên Linux/macOS).

---

## Cách 1: Chạy thử ngay trên thẻ ảo jCardSim (Không cần Database)

Phần JavaCard Applet và jCardSim có thể cài lên thẻ ảo và chạy độc lập ngay lập tức mà không cần khởi động PostgreSQL.

### 1. Chạy Demo tương tác APDU trên thẻ ảo (`JCardSimDemoMain`)

Demo sẽ tự động tạo thẻ ảo `CardSimulator`, cài `LibraryCardApplet` (AID `A00000006203010C0101`), gắn vào đầu đọc ảo `CardTerminalSimulator` (`javax.smartcardio`), và chạy toàn bộ kịch bản APDU ISO 7816-4:

**Windows (PowerShell):**
```powershell
cd smart-card-project-be
.\mvnw.cmd compile exec:java "-Dexec.mainClass=smart.card.smart_card_project.smartcard.JCardSimDemoMain"
```

**Linux / macOS:**
```bash
cd smart-card-project-be
chmod +x mvnw
./mvnw compile exec:java -Dexec.mainClass="smart.card.smart_card_project.smartcard.JCardSimDemoMain"
```

Kịch bản lệnh APDU được thực thi:
1. `SELECT` Applet (`00 A4 04 00 0A A00000006203010C0101`) → `SW=9000`
2. `GET_STATUS` (`80 F2 00 00 05`) → kiểm tra số lần thử còn lại (`03`), trạng thái xác thực, trạng thái khóa
3. `READ_DATA` khi chưa nhập PIN (`80 B0 00 00 00`) → bị từ chối với `SW=6982` (`SW_PIN_REQUIRED`)
4. `VERIFY_PIN` sai (`000000`) → `SW=63C2` (còn 2 lần thử)
5. `VERIFY_PIN` đúng (`123456`) → `SW=9000`
6. `WRITE_DATA` (`80 D0 ...`) & `READ_DATA` (`80 B0 ...`) → ghi và giải mã dữ liệu AES-128 trên EEPROM thẻ ảo (`RD001|SV2024001|Nguyen Van A`)
7. `CHANGE_PIN` (`123456` → `654321`) → `SW=9000`, dữ liệu EEPROM vẫn giải mã chính xác bằng khóa mới
8. Nhập sai PIN liên tiếp 3 lần → `63C2` → `63C1` → `6983` (`SW_PIN_BLOCKED`)
9. `UNBLOCK_PIN` (`80 2C 00 00`) → mở khóa thẻ và reset bộ đếm thử về `03` (`SW=9000`)

### 2. Chạy Unit Test cho JavaCard Applet (`LibraryCardAppletTest`)

**Windows (PowerShell):**
```powershell
cd smart-card-project-be
.\mvnw.cmd test "-Dtest=LibraryCardAppletTest"
```

**Linux / macOS:**
```bash
cd smart-card-project-be
./mvnw test -Dtest=LibraryCardAppletTest
```

---

## Cách 2: Chạy Spring Boot Backend với PostgreSQL

### Bước 1: Tạo file `.env` từ `.env.example`

Tại thư mục gốc `smart-card-project/`:

**Windows (PowerShell):**
```powershell
Copy-Item .env.example .env
```

**Linux / macOS:**
```bash
cp .env.example .env
```

Mở file `.env` và điền mật khẩu + 2 khóa Base64 256-bit (32 bytes) cho `APP_JWT_SECRET` và `APP_ADMIN_MASTER_KEY`. Bạn có thể sinh khóa ngẫu nhiên bằng lệnh:

**Windows (PowerShell):**
```powershell
[Convert]::ToBase64String((System.Security.Cryptography.RandomNumberGenerator::GetBytes(32)))
```

**Linux / macOS:**
```bash
openssl rand -base64 32
```

Đảm bảo các biến quan trọng trong `.env` khớp với PostgreSQL của bạn:
- `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`
- `SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/smart_card_library`
- `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`
- `APP_JWT_SECRET`, `APP_ADMIN_MASTER_KEY`
- `APP_DEFAULT_ADMIN_USERNAME`, `APP_DEFAULT_ADMIN_PASSWORD`

### Bước 2: Khởi động PostgreSQL

Nếu dùng Docker, chạy riêng service `postgres` từ thư mục gốc:
```bash
docker compose up -d postgres
```
*(Hoặc tạo database `smart_card_library` trên PostgreSQL cài đặt cục bộ tại cổng `5432`.)*

### Bước 3: Chạy Spring Boot Backend

Backend tự động nạp biến môi trường từ `.env` / `../.env` (cấu hình trong `application.properties`) và chạy Flyway migration (`V1__init_schema.sql`).

**Windows (PowerShell):**
```powershell
cd smart-card-project-be
.\mvnw.cmd spring-boot:run
```

**Linux / macOS:**
```bash
cd smart-card-project-be
./mvnw spring-boot:run
```

Kiểm tra backend đã sẵn sàng:
```bash
curl http://localhost:8080/actuator/health
```
Kết quả mong đợi: `{"status":"UP"}`.

### Bước 4: Chạy toàn bộ test (yêu cầu PostgreSQL đang chạy trên `localhost:5432`)

```powershell
cd smart-card-project-be
.\mvnw.cmd test
```

---

## Bảng mã lệnh APDU của `LibraryCardApplet`

| Thao tác | CLA | INS | P1 | P2 | Dữ liệu gửi | Mô tả |
| --- | --- | --- | --- | --- | --- | --- |
| `SELECT` | `0x00` | `0xA4` | `0x04` | `0x00` | `A00000006203010C0101` | Chọn Applet trên thẻ |
| `VERIFY_PIN` | `0x80` | `0x20` | `0x00` | `0x00` | `<PIN bytes>` | Xác thực PIN (`9000`, sai `63Cx`, khóa `6983`) |
| `CHANGE_PIN` | `0x80` | `0x24` | `0x00` | `0x00` | `[lenOld][old][lenNew][new]` | Đổi PIN và mã hóa lại EEPROM |
| `UNBLOCK_PIN` | `0x80` | `0x2C` | `0x00`/`0x01` | `0x00` | Trống hoặc `<newPIN>` (`P1=01`) | Admin mở khóa thẻ / đặt lại PIN |
| `WRITE_DATA` | `0x80` | `0xD0` | `0x00` | `0x00` | `<UTF-8 summary>` | Mã hóa AES-128 và lưu vào EEPROM |
| `READ_DATA` | `0x80` | `0xB0` | `0x00` | `0x00` | `Le = 256` | Giải mã và đọc dữ liệu từ EEPROM |
| `GET_STATUS` | `0x80` | `0xF2` | `0x00` | `0x00` | `Le = 5` | Trả về `[tries, validated, blocked, lenHi, lenLo]` |

## API Endpoints hiện có

- `GET /actuator/health` — Kiểm tra trạng thái ứng dụng (public)
- `POST /api/v1/admin/auth/login` — Đăng nhập Admin và nhận JWT (public)
- `GET /api/v1/admin/audit-logs` — Tra cứu nhật ký thao tác thẻ phân trang (yêu cầu `Authorization: Bearer <token>`)
