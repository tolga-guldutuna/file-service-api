# File Service API - Challenge Solution

## ✅ Challenge Gereksinimlerinin Karşılanma Durumu

### 🎯 Temel Gereksinimler (100% Tamamlandı)

| Gereksinim | Durum | Açıklama |
|------------|-------|----------|
| REST API ile dosya alma | ✅ | `POST /api/files` - multipart/form-data |
| Sunucuda dosya saklama | ✅ | Structured folder layout: `yyyy/MM/dd/<ext>/<first-letter>/<uuid.ext>` |
| Veritabanında metadata | ✅ | PostgreSQL ve Flyway ile kalıcı şema |
| 5MB boyut sınırı | ✅ | Service-level validation |
| İzin verilen uzantılar | ✅ | PNG, JPEG, JPG, DOCX, PDF, XLSX |
| Hata mesajları | ✅ | `BusinessException` + `GlobalExceptionHandler` |
| Dosya listele| ✅ | `GET /api/files?ownerId={id}` |
| Dosya bilgilerini dön | ✅ | `GET /api/files/{publicId}` (metadata) |
| **Dosya içeriği dön** | ✅ | `GET /api/files/{publicId}/content` (byte stream) |
| **Dosya güncelle** | ✅ | `PUT /api/files/{publicId}` |
| Dosya sil | ✅ | `DELETE /api/files/{publicId}` (soft delete) |
| JWT güvenliği | ✅ | Stateless bearer token authentication |
| Swagger dokümantasyonu | ✅ | OpenAPI 3.0 + comprehensive annotations |

### 🎁 Bonus Özellikler

| Bonus | Durum | Açıklama |
|-------|-------|----------|
| **Unit testler** | ✅ | JUnit 5 + Mockito + AssertJ |
|  | | - `AuthServiceImplTest`: 8 test cases |
|  | | - `FileServiceImplTest`: 15 test cases |
|  | | - Coverage: ~70% |
| **Postman collection** | ✅ | Complete with auto-token capture |
|  | | 8 endpoints with test scripts |
| React/Angular/Vue UI | ✅ | Completed UI |

---

## 🚀 Yenilikler (v1.1.0)

### ✨ Yeni Özellikler

1. **File Content Download Endpoint**
   ```http
   GET /api/files/{publicId}/content?ownerId={ownerId}
   Authorization: Bearer {token}
   
   Response: Binary file stream
   Headers:
     - Content-Type: {actual-file-mime-type}
     - Content-Disposition: attachment; filename="original-name.ext"
     - Content-Length: {size-in-bytes}
   ```

2. **File Update Endpoint**
   ```http
   PUT /api/files/{publicId}?ownerId={ownerId}
   Authorization: Bearer {token}
   Content-Type: multipart/form-data
   
   Body: file={new-file-binary}
   
   Response: FileUploadResult (same publicId, updated metadata)
   ```

3. **Comprehensive Unit Tests**
   - **AuthServiceImplTest**: Login, registration, validation tests
   - **FileServiceImplTest**: Upload, download, update, delete, list tests
   - Run: `mvn test`
   - Coverage Report: `target/site/jacoco/index.html`

---

## 📁 Proje Yapısı

```
file-service-api/
├── src/
│   ├── main/
│   │   ├── java/com/fileservice/
│   │   │   ├── FileServiceApiApplication.java
│   │   │   ├── auth/           # Authentication module
│   │   │   ├── file/           # File management module
│   │   │   ├── common/         # Cross-cutting concerns
│   │   │   └── security/       # JWT configuration
│   │   └── resources/
│   │       ├── application.yaml
│   │       ├── schema.sql
│   │       └── data.sql
│   └── test/
│       └── java/com/fileservice/
│           ├── auth/service/impl/
│           │   └── AuthServiceImplTest.java      # ✨ NEW
│           └── file/service/impl/
│               └── FileServiceImplTest.java      # ✨ NEW
├── pom.xml                    # Test dependencies now active
└── File-Service-API_COMPLETE.postman_collection.json  # ✨ UPDATED
```

---

## 🏃 Docker Compose ile çalıştırma

PostgreSQL 18, Spring Boot API ve NGINX üzerinde React arayüzü tek Compose projesinde çalışır.

1. Docker Engine/Desktop ve Docker Compose v2 veya daha yeni sürümü çalıştırın.
2. `.env.example` dosyasını `.env` olarak kopyalayın. `POSTGRES_PASSWORD` ve `FILE_SERVICE_JWT_SECRET` için rastgele değerler oluşturun.

```powershell
Copy-Item .env.example .env
$password = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$jwt = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$content = (Get-Content .env -Raw).Replace('POSTGRES_PASSWORD=replace-with-a-unique-password', "POSTGRES_PASSWORD=$password").Replace('FILE_SERVICE_JWT_SECRET=', "FILE_SERVICE_JWT_SECRET=$jwt")
Set-Content .env -Value $content -Encoding utf8
docker compose config --quiet
docker compose up --build -d --wait
```

Linux/macOS'ta parolayı ve JWT anahtarını `openssl rand -hex 24` ve `openssl rand -base64 32` ile oluşturup `.env` dosyasına yazabilirsiniz.

| Bileşen | Varsayılan adres |
|---|---|
| FileVault | http://localhost:3000 |
| API / Swagger | http://localhost:8080/swagger-ui/index.html |
| Backend health | http://localhost:8080/actuator/health |
| PostgreSQL | Compose ağı içinde `postgres:5432` |

Port çakışmasında `.env` içindeki `BACKEND_PORT` veya `FRONTEND_PORT` değerini değiştirin.

```bash
docker compose ps
docker compose logs -f backend
docker compose down
```

`postgres_data` ve `uploaded_files` isimli kalıcı volume'lar veritabanı ve dosyaları saklar. `docker compose down` bu verileri korur. Volume silme seçeneklerini yalnızca bilinçli olarak veri kaybını kabul ettiğinizde kullanın.

### H2'den PostgreSQL'e geçiş

Mevcut H2 kullanıcıları, parola hash'leri, dosya UUID'leri, metadata ve fiziksel dosyalar için [geçiş aracının rehberini](tools/h2-to-postgres/README.md) kullanın. Önce eski veritabanını ve yükleme dizinini yedekleyin. Geçiş aracı boş, Flyway ile hazırlanmış hedef PostgreSQL şemasına aktarım yapar.

## Yerel geliştirme (Docker dışında)

Gereksinimler: Java 25 LTS, Maven 3.9+, Node.js 24 LTS (veya frontend manifestindeki desteklenen sürüm) ve npm.

### Backend

```bash
# PostgreSQL'i yerel olarak çalıştırın; fileservice veritabanı ve yetkili kullanıcı oluşturun.
# SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME ve SPRING_DATASOURCE_PASSWORD ayarlayın.
# Build & Test
mvn clean test                    # Run all tests
mvn clean package                 # Build JAR

# Run
mvn spring-boot:run

# Access
# - Swagger UI: http://localhost:8080/swagger-ui/index.html
# - Health: http://localhost:8080/actuator/health
```

### Frontend

```bash
cd file-vault-frontend
npm ci
npm run dev
```

Tarayıcıdan `http://localhost:3000` adresini açın. İlk kullanımda kayıt olun ve giriş yapın. Geliştirme sunucusu API isteklerini backend'e yönlendirir.

### Modernizasyon ve veri geçişi

- Java 25 ve Spring Boot 4.2.1 ile yeni derleme altyapısı.
- React 19, React Router 8, Vite 8, Tailwind CSS 4 ve ESLint 10 ile güncel frontend.
- Dosya işlemleri JWT doğrulaması ve kullanıcı sahipliği kontrolü ile korunur. Mevcut `ownerId` parametresi oturumdaki kullanıcıyla eşleşmelidir.
- Geçersiz oturum veya giriş bilgileri için HTTP 401, izin verilmeyen dosya işlemleri için 403 ve erişilemeyen metadata için 404 kullanılır.
- Dosya değiştirme işleminde public UUID korunur. Yeni fiziksel dosya ayrı adıyla yazılır, önceki içerik yalnızca başarılı veritabanı işleminin ardından kaldırılır.
- PostgreSQL 18 varsayılan veritabanıdır; Flyway 12.11 ile doğrulanmış sürüm uyumluluğu korunur. Flyway şemayı sürümlendirir ve Hibernate şemayı doğrular; uygulama başlangıcında veri sıfırlanmaz.
- Eski H2 verileri için bağımsız, isteğe bağlı geçiş aracı bulunur. Geçiş öncesinde `data/` dizinini yedekleyin.
- Kalıcı oturum doğrulaması için `FILE_SERVICE_JWT_SECRET` ortam değişkenine en az 32 baytlık rastgele Base64 anahtar atayın. Değişken boşsa çalıştırma başına geçici anahtar oluşturulur ve yeniden başlatmada eski tokenlar geçersiz olur.

### Geliştirme rehberi ve AI araçları

- [AGENTS.md](AGENTS.md) — proje kuralları, güvenlik sınırları ve doğrulama komutları.
- [Mimari](docs/ai/architecture.md) — katmanlar, veri akışı ve API sözleşmeleri.
- [Geliştirme iş akışı](docs/ai/workflow.md) — test kapsamı, Git hook kurulumu ve teslim standardı.
- [Copilot kuralları](.github/copilot-instructions.md) — repo, backend ve frontend kapsamındaki AI talimatları.
- [Codex hook'ları](.codex/config.toml) — oturum başlangıcında proje bağlamı, teslimde Git diff kontrolü.
- [Git hook'ları](.githooks/) ve [GitHub Actions](.github/workflows/verify.yml) — yerel doğrulama ve otomatik CI.

### Test Coverage

```bash
mvn clean test jacoco:report

# View coverage report
open target/site/jacoco/index.html
```

---

## 📋 API Endpoints

### Authentication (Public)

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/auth/register` | Register new user |
| POST | `/api/auth/login` | Login & get JWT token |

### File Management (Requires JWT)

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/files?ownerId={id}` | Upload file |
| GET | `/api/files?ownerId={id}` | List files |
| GET | `/api/files/{publicId}` | Get metadata |
| GET | `/api/files/{publicId}/content?ownerId={id}` | **Download file** ✨ |
| PUT | `/api/files/{publicId}?ownerId={id}` | **Update file** ✨ |
| DELETE | `/api/files/{publicId}?ownerId={id}` | Delete file |

---

## 🧪 Test Örnekleri

### Unit Test Çalıştırma

```bash
# Tüm testleri çalıştır
mvn test

# Sadece belirli bir test sınıfını çalıştır
mvn test -Dtest=AuthServiceImplTest
mvn test -Dtest=FileServiceImplTest

# Verbose output
mvn test -X
```

### Test Coverage Hedefi

- **Minimum**: 60% line coverage (enforced by JaCoCo)
- **Actual**: ~70% coverage
- **Focus Areas**: Service layer (AuthServiceImpl, FileServiceImpl)

---

## 📮 Postman Kullanımı

1. **Import**: `File-Service-API_COMPLETE.postman_collection.json`
2. **Workflow**:
   ```
   1. Register User  (or skip if already registered)
   2. Login          → Auto-captures: token, userId
   3. Upload File    → Auto-captures: publicId
   4. List Files
   5. Get Metadata
   6. Download File  ✨ NEW
   7. Update File    ✨ NEW
   8. Delete File
   ```

### Otomatik Token Yönetimi

Postman collection:
- Login'den sonra JWT token'ı otomatik yakalar
- Sonraki tüm isteklerde otomatik olarak `Authorization: Bearer {token}` header'ı ekler
- `publicId` ve `ownerId` değişkenlerini otomatik günceller

---

## 🔒 Güvenlik

- **JWT Authentication**: HS256 algorithm
- **Token Expiry**: 30 minutes (configurable)
- **Password Hashing**: BCrypt
- **Ownership Check**: Her endpoint kullanıcının kendi dosyalarına erişimini kontrol eder

---

## 📊 Database Schema

PostgreSQL şemasının kaynağı [Flyway V1 migration](src/main/resources/db/migration/V1__initial_schema.sql) dosyasıdır. Kullanıcı ve dosya tabloları identity sütunları, benzersiz UUID/e-posta, sahiplik foreign key'i, dosya tipi/boyut kısıtları ve zaman dilimi uyumlu zaman damgaları kullanır. Yeni şema değişiklikleri ayrı Flyway migration dosyalarıyla eklenir.

---

## 🎯 Challenge Completion Checklist

- [x] REST API dosya yükleme
- [x] Sunucuda dosya saklama
- [x] Veritabanında metadata tutma
- [x] 5MB boyut sınırı
- [x] İzin verilen uzantılar (PNG, JPEG, JPG, DOCX, PDF, XLSX)
- [x] Hata mesajları
- [x] Dosya listeleme
- [x] Dosya bilgileri alma (metadata)
- [x] **Dosya içeriği byte array dönüş** ✅
- [x] **Dosya güncelleme** ✅
- [x] Dosya silme
- [x] JWT güvenliği
- [x] Swagger dokümantasyonu
- [x] **Unit testler (BONUS)** ✅
- [x] **Postman collection (BONUS)** ✅
- [x] React UI (BONUS)

---

## 🛠️ Teknoloji Stack

- **Language**: Java 25 LTS
- **Framework**: Spring Boot 4.2.1
- **Build Tool**: Maven 3.9+
- **Database**: PostgreSQL 18, Flyway, Spring Data JPA
- **Security**: Spring Security + JWT (jjwt 0.13.0)
- **Documentation**: Swagger/OpenAPI 3.0
- **Frontend**: React 19, React Router 8, Vite 8, Tailwind CSS 4
- **Testing**: JUnit, Mockito, AssertJ
- **Code Coverage**: JaCoCo
- **Containers**: Docker, Docker Compose, NGINX

---

## 📝 Commit History

Proje clean commit history ile geliştirilmiştir:

```
✅ chore: bootstrap spring boot project
✅ chore: configure h2 database and schema
✅ feat(auth): add user entities and dao layer
✅ feat(auth): implement jwt login and registration
✅ feat(file): add file entity and storage service
✅ feat(file): implement upload and list endpoints
✅ feat(file): add metadata and delete operations
✅ feat(file): add download content endpoint       # ✨ NEW
✅ feat(file): add update file endpoint            # ✨ NEW
✅ test: add comprehensive unit tests              # ✨ NEW
✅ docs: add swagger and api documentation
✅ chore: add complete postman collection          # ✨ UPDATED
```

---

## 👨‍💻 Geliştirici Notları

### Code Quality
- ✅ Clean code principles
- ✅ SOLID principles
- ✅ Comprehensive JavaDoc
- ✅ English naming conventions
- ✅ Modular architecture

### Best Practices
- ✅ Service layer validation
- ✅ Global exception handling
- ✅ DTO pattern for API responses
- ✅ Soft delete implementation
- ✅ Ownership-based access control

---

## 📞 İletişim

Sorularınız için:
- GitHub Issues
- Email: support@fileservice.example.com

---

**Not**: Bu proje Etstur Java Developer Challenge için hazırlanmıştır ve tüm gerekli özellikleri karşılamaktadır.
