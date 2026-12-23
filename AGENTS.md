# File Service API — development instructions

## Project

Authenticated file storage REST API and FileVault web client. The backend is a Java 25/Spring Boot Maven application, with PostgreSQL 18 metadata and files stored on disk. Flyway manages the schema. The frontend lives in `file-vault-frontend/` and uses React, Vite and Tailwind CSS. Docker Compose runs PostgreSQL, the backend and the NGINX-served frontend.

Read [architecture](docs/ai/architecture.md) and [development workflow](docs/ai/workflow.md) before changes involving multiple layers.

## Working agreements

- Write source identifiers, source comments and commit messages in English. Follow the requested language for user-facing communication.
- Inspect the working tree before edits. Preserve local changes and runtime data, and keep changes focused on the task.
- Use the existing controller, service, repository and DTO boundaries. Do not introduce a parallel architecture for a small change.
- Maintain the REST paths, request shape, response fields and frontend compatibility unless a contract change is explicitly requested. Update OpenAPI annotations, documentation and Postman examples together when a contract changes.
- Verify versions against official release documentation and registries. Do not use preview, snapshot or release-candidate dependencies without a specific reason and approval.
- Keep npm lockfiles in sync. Do not add generated build output, IDE state, logs, databases, uploads or credentials to Git.
- Never modify an existing database to test a change. Use a temporary storage directory and isolated database.

## Backend rules

- Keep HTTP concerns in controllers, business logic and transactions in services, and queries in repositories.
- Derive file ownership from verified authentication; never trust client-supplied owner IDs. Enforce ownership on every file operation including metadata.
- Preserve the 5 MiB limit and allowed extensions (PNG, JPEG, JPG, PDF, DOCX, XLSX). Validate server-side and treat uploaded names and content types as untrusted.
- Keep paths under the configured storage root. Handle partial writes and transaction failures without losing the previous file.
- Keep password hashing and JWT validation in their existing security components. Never log tokens, passwords, or uploaded contents. Use environment-based configuration for deployment secrets.
- Evolve the PostgreSQL schema with new versioned Flyway migrations in `src/main/resources/db/migration/`. Keep applied migrations immutable; Hibernate validates the mapped schema. Keep development and test data isolated from existing databases.
- Preserve PostgreSQL identities, UTC timestamps, stored file paths and access controls during migrations. Legacy H2 support belongs only in the opt-in migration tool, never the runtime.
- Use constructor injection, explicit DTOs, and meaningful exceptions. Add regression coverage for authorization, validation, storage and database changes.

## Frontend rules

- Keep HTTP calls in `src/services/api.js`, authentication state in context, routing in `App.jsx`, and shared UI in components.
- Handle pending, success, empty and failure states. Preserve accessible keyboard controls and labels.
- Never rely on browser-side checks for authorization or file validation. Preserve the server's error response rather than silently ignoring failures.
- Use the existing design tokens and Tailwind utilities. Review any changed screens at desktop and mobile widths.
- Avoid duplicating authentication, networking and derived state logic across pages.

## Verification

From the repository root, run `mvn clean verify` for backend changes.

From `file-vault-frontend/`, run `npm ci`, `npm run lint` and `npm run build` for frontend changes. Run the available test scripts and inspect dependency audit results before dependency changes.

For cross-layer changes, smoke-test registration, login, upload, list, metadata, download, replacement and deletion with two distinct users. Test missing or invalid JWTs, mismatched owner IDs, invalid extensions and the maximum size boundary.

For database and container changes, run `docker compose config --quiet`, build and start an isolated Compose project, then verify backend readiness, the frontend API proxy, Flyway schema validation, CRUD and volume persistence after recreation. Keep database and upload volumes when stopping the user's stack.

Review `git diff --check` and `git status --short` before delivery. Report the actual commands, results and outstanding limitations. Never claim a test was run when it was not.

## Code review priorities

Prioritize authentication bypass, cross-user file access, path traversal, data loss during replacement or restart, secret exposure, incorrect multipart limits, incompatible dependencies, and broken API contracts. Check that the tests exercise the relevant failure modes.
