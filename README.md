# File Service API

**English summary:** File Service API is a JWT-secured file management API with the FileVault React web interface. Users register, then upload, download, replace and soft-delete their own files. PostgreSQL stores users and file metadata, and file contents live on a persistent volume. Stack: Java 25, Spring Boot 4.2.1, PostgreSQL 18, Flyway, React 19, Vite 8 and Docker Compose. The repository also includes AGENTS.md, Copilot instructions, Codex hooks and Git hooks for an AI-assisted development workflow. Quick start: copy .env.example to .env, set POSTGRES_PASSWORD and FILE_SERVICE_JWT_SECRET, then run docker compose up --build -d --wait. The detailed guide below is in Turkish.

JWT kimlik doğrulamalı dosya yönetimi API'si ve FileVault web arayüzü. PostgreSQL kullanıcıları ve dosya metadata'sını tutar. Dosya içeriği ayrı bir kalıcı volume'da saklanır. Kayıt, yükleme, indirme, değiştirme ve yumuşak silme desteklenir.

**Başlangıç** · [Docker Compose](#docker-compose-ile-çalıştırma) · [API sözleşmesi](#api-sözleşmesi) · [Mimari](docs/ai/architecture.md) · [H2 geçişi](tools/h2-to-postgres/README.md)

## Proje yapısı

- `src/main/java/com/fileservice/` — REST API, yetkilendirme ve depolama.
- `src/main/resources/db/migration/` — Flyway şema sürümleri.
- `file-vault-frontend/` — React arayüzü.
- `tools/h2-to-postgres/` — bağımsız eski veri aktarım aracı.
- `scripts/` — Compose uçtan uca doğrulaması.

## Docker Compose ile çalıştırma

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

### Doğrulama kapsamı

| Kontrol | Komut veya koşul |
|---|---|
| Java birim ve MVC testleri | `mvn -B -ntp clean verify` |
| Gerçek PostgreSQL testi | Geçici veritabanı oluşturun. `FILE_SERVICE_POSTGRES_TEST_URL`, `FILE_SERVICE_POSTGRES_TEST_USERNAME` ve `FILE_SERVICE_POSTGRES_TEST_PASSWORD` tanımlayıp aynı komutu çalıştırın. |
| H2 taşıma testi | [Taşıma aracının test rehberi](tools/h2-to-postgres/README.md#integration-test) |
| Frontend | `npm ci && npm run lint && npm run build` (`file-vault-frontend/`) |
| Uçtan uca API | Yalıtılmış Compose ortamında `python scripts/compose-smoke.py --url http://127.0.0.1:3000` |

PostgreSQL test URL'si verilmezse gerçek veritabanı testi atlanır. Uçtan uca test deneme kullanıcıları oluşturur. Üretim verisi yerine geçici ortam kullanın. [GitHub Actions](../../actions) ve [geliştirme iş akışı](docs/ai/workflow.md).

### Sorun giderme

- Port kullanımda ise `.env` içindeki `FRONTEND_PORT` veya `BACKEND_PORT` değerini değiştirin.
- Backend sağlıksızsa `docker compose logs backend postgres` ile ilk hatayı inceleyin. PostgreSQL, mevcut volume için parola değişikliklerini `.env` dosyasından otomatik uygulamaz.
- Dosya metadata'sı görünmesine rağmen içerik açılamıyorsa yükleme volume'unun eşleştiğini kontrol edin. Yedek ve taşıma işlemlerinde PostgreSQL ile dosya volume'unu birlikte ele alın.

### Test Coverage

```bash
mvn clean jacoco:prepare-agent verify jacoco:report

# View coverage report
open target/site/jacoco/index.html
```

---

## API sözleşmesi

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
