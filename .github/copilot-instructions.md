# Copilot instructions

Follow the repository's [AGENTS.md](../AGENTS.md). Use the [architecture](../docs/ai/architecture.md) and [workflow](../docs/ai/workflow.md) as context for implementation and code review.

- Preserve the REST API and existing storage data.
- Enforce JWT authentication and file ownership on the server.
- Use Java 25, the Spring Boot dependency management in `pom.xml`, and the frontend dependency versions in `file-vault-frontend/package.json`.
- Use PostgreSQL and versioned Flyway migrations. Treat Compose data volumes and migration backups as persistent user data. Run container checks in isolated projects.
- Keep changes narrow, test them with the repository commands, and never commit database files, logs, uploaded content or credentials.
- Prefer small, independently reviewable changes. Explain verification and any known limitations in the pull request.
