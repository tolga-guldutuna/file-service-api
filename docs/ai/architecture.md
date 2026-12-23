# Architecture and project context

## System boundaries

```mermaid
flowchart LR
    Browser[FileVault web client] --> NGINX[NGINX frontend and API proxy]
    NGINX -->|JWT and HTTP| API[Spring Boot REST controllers]
    API --> Auth[Authentication service]
    API --> Files[File service]
    Auth --> DB[(PostgreSQL metadata database)]
    Files --> DB
    Files --> Disk[(Persistent upload volume)]
```

The application provides registration and login, JWT-authenticated file uploads, file discovery, metadata retrieval, binary download, replacement and soft deletion.

| Area | Source | Responsibility |
|---|---|---|
| Authentication | `src/main/java/com/fileservice/auth` | Users, registration, login and password hashing |
| File management | `src/main/java/com/fileservice/file` | File metadata, ownership and physical storage |
| Shared infrastructure | `src/main/java/com/fileservice/common` | Security, JWT, CORS, OpenAPI and errors |
| Database/configuration | `src/main/resources` | Flyway migrations, environment configuration and logging |
| Backend tests | `src/test/java` | Controller, service, security and integration behavior |
| Browser client | `file-vault-frontend/src` | Routes, auth context, screens, API client and styles |
| API examples | `File-Service-API_COMPLETE.postman_collection.json` | Manual API exploration and automated token capture |
| Container deployment | `compose.yaml`, Dockerfiles and NGINX configuration | Isolated PostgreSQL, API, UI, health checks and data volumes |
| Legacy migration | `tools/h2-to-postgres/` | One-time H2 metadata conversion to an initialized PostgreSQL database |

## Contracts and invariants

- JWT identity is the source of the current user. A supplied owner ID may only identify that same user.
- A public UUID identifies a stored file; knowing it must never grant access to another user's content.
- The supported file types are PNG, JPG, JPEG, PDF, DOCX and XLSX. The file limit is 5 MiB (5 × 1024 × 1024 bytes).
- The service stores metadata in PostgreSQL and the bytes in the configured file directory. A replacement retains the public UUID and uses a new physical filename. The previous file is removed after a successful transaction; new content is cleaned up on rollback.
- Invalid authentication returns 401. Unauthorized owner operations return 403. Missing files and metadata unavailable to the current user return 404.
- Soft deletion removes a record from active queries. It does not imply immediate physical deletion.
- The frontend sends JSON for authentication and multipart form data for file uploads/replacements.
- Existing database schema and on-disk file paths are migration constraints.

## Configuration and security

Review the active Spring profile and `application*.yaml` before changing runtime configuration. Use deployment-specific secrets and paths; keep local data, logging output and local environment files out of source control. Inspect OpenAPI and CORS settings when modifying API paths or deployment origins.

Compose keeps PostgreSQL on its internal network and binds the web and API ports to loopback. The `postgres_data` and `uploaded_files` volumes survive container restarts. Flyway applies pending PostgreSQL migrations before Hibernate validates entity mappings. JWT signing secrets and database credentials come from the environment. NGINX proxies browser requests under `/api` and serves SPA routes.

For data model changes, check the entity mappings, schema, repository queries, test fixtures and backward compatibility with existing data together.

## Common change examples

- Add a file metadata field: update schema and entity, DTO mapping, OpenAPI contract, service tests and any consumer displaying it.
- Add a file type: update validation, database constraints, frontend validation and regression tests together.
- Change authentication: check JWT parsing, filter order, failure status codes, browser session handling, and unauthorized requests against all protected endpoints.
- Upgrade dependencies: verify Java/Node compatibility, migrations, lockfile and all relevant builds before merging.
