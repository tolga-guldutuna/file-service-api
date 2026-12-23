# AI-assisted development workflow

## Discover and plan

1. Read AGENTS.md and architecture.md.
2. Inspect Git status, relevant files, tests, dependency manifests and existing behavior.
3. State the intended behavior, boundaries and acceptance criteria for changes across components.
4. Use a branch or isolated worktree for substantive changes.
5. Consult current official product documentation and release notes for API and dependency migrations.

## Implement and verify

| Change | Minimum checks |
|---|---|
| Backend implementation | Maven test/verify, focused service/controller tests |
| JWT or ownership logic | Valid/missing/invalid token, two-user isolation, forbidden mismatched owner |
| File handling | Upload, invalid extension/size, download, update, soft deletion, storage failure |
| Schema/configuration | Fresh isolated PostgreSQL, Flyway migrations, Hibernate validation, restart persistence, existing schema compatibility |
| Frontend implementation | npm ci, lint, build; browser smoke test for user-visible flows |
| Dependency update | Compatibility, resolved versions, tests/build, frontend npm audit |
| API contract change | Backend tests, OpenAPI, Postman and frontend integration |
| Documentation/hooks | Link/path accuracy, syntax and hook execution against a safe fixture |
| Docker and Compose | Config validation, container build, health checks, API proxy and a full isolated CRUD smoke test |

Use isolated runtime paths. Never use a user's real database or files as test fixtures. Do not put secret values into logs, prompts or sample payloads.

## Hooks and local checks

Repository-owned Git hooks are in `.githooks/`. Enable them per repository from the repository root with:

```bash
git config --local core.hooksPath .githooks
```

Local Git configuration is shared by linked worktrees. Inspect `git config --show-origin --get core.hooksPath` before replacing an existing setting. If worktree-specific configuration is already enabled, use `git config --worktree core.hooksPath .githooks` instead.

The pre-commit hook checks staged whitespace and prevents accidental inclusion of runtime data, dependencies and credentials files. The pre-push hook runs backend verification and frontend lint/build. The checks are also available manually:

```bash
git diff --cached --check
mvn clean verify
cd file-vault-frontend
npm ci
npm run lint
npm run build
```

Hooks are local and opt-in. Do not bypass a failing hook to report a change as verified.

### Codex lifecycle hooks

`.codex/config.toml` defines two read-only command hooks:

- `SessionStart` reports whether there are local changes and supplies the project's verification commands.
- `Stop` checks staged and unstaged changes for whitespace errors and reports a message if Git detects a problem.

Codex requires project trust and hook review before these commands can execute. Inspect `.codex/hooks/check.mjs` and approve the hook through Codex's hook trust interface if appropriate. The hooks do not run tests or modify files; use the verification commands for the relevant change.

Manual script checks from the root:

```bash
node .codex/hooks/check.mjs start
node .codex/hooks/check.mjs stop
```

GitHub Actions runs backend verification with PostgreSQL integration and migration tests, frontend reproducible build/lint, and Docker Compose smoke verification in separate jobs for pull requests and selected branches. Inspect the job logs for failures before merging.

When changing Docker or PostgreSQL, use the Compose configuration from the repository root with a distinct project name, ports, secrets and volumes for tests. Avoid pointing integration tests at the user's deployment. Use `docker compose down` to stop testing containers; remove only the explicitly isolated test volumes when appropriate. The legacy migration tool must be tested against a synthetic backed-up H2 database and an empty PostgreSQL schema.

For a disposable Compose stack, run `python scripts/compose-smoke.py --url http://127.0.0.1:3000` (adjust the port for the isolated stack). It exercises the frontend proxy, JWT, two-user ownership, upload/list/metadata/download, replacement and deletion.

## Handoff

Summarize the actual changed files and behavior, the executed verification commands, results, limitations and any migration steps. Identify unverified behavior explicitly. Keep generated data out of commits and review the staged diff.

For a larger follow-up, record why the change is needed, affected modules, compatibility assumptions, acceptance criteria and current blockers in the pull request or task description. Keep lasting architectural decisions in the project documentation.
