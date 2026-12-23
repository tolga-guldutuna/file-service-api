# One-time H2 to PostgreSQL migration

This standalone Java 25 utility imports metadata into a fresh PostgreSQL database. The application itself no longer needs the H2 driver.

## 1. Prepare both systems

1. Stop the old application so uploads, replacements and deletes cannot change the data during the backup.
2. Copy the entire old data directory to a separate backup location (including the H2 `.mv.db` file and the complete configured upload root, normally `data/files`). Keep the original and the backup intact. Protect both from unauthorized access.
3. Start the PostgreSQL-based application once to apply the Flyway migrations. Stop its backend and frontend while importing. Keep PostgreSQL running. The utility requires successful Flyway migration V1 in the public schema, empty `users` and `files` tables, and a PostgreSQL user with permission to insert, lock and alter both tables.
4. Determine the timezone in effect when the original H2 application wrote its timezone-free SQL timestamps. Set `H2_TIMESTAMP_ZONE` accordingly (e.g. `Europe/Istanbul`). The default is UTC. The utility converts these values to UTC; it rejects ambiguous or nonexistent times during DST transitions. For columns already stored as TIMESTAMP WITH TIME ZONE, the original offset determines the UTC instant regardless of this setting.

## 2. Build the migration tool

From the repository root:

```powershell
mvn -f tools/h2-to-postgres/pom.xml clean package
```

The executable is `tools/h2-to-postgres/target/h2-to-postgres.jar`. It includes the H2 and PostgreSQL JDBC drivers.

## 3. Run once

Use environment variables from your own protected configuration. Required values:

- `PG_JDBC_URL`, e.g. `jdbc:postgresql://localhost:5432/fileservice` or `jdbc:postgresql://postgres:5432/fileservice` on the Compose network.
- `PG_USER` and `PG_PASSWORD` for the target database.
- `H2_USER` defaults to `sa`. Set `H2_PASSWORD` if the backup has a password.
- `H2_TIMESTAMP_ZONE` as described above.

Supply the path of the **backup copy** including the `.mv.db` extension. For a locally reachable PostgreSQL instance:

```powershell
java -jar tools/h2-to-postgres/target/h2-to-postgres.jar C:/backups/file-service-db.mv.db
```

For a PostgreSQL instance on the Compose network, use a read-only bind mount for the backup and the tool.

```powershell
$backup = "C:/backups/file-service-data"
$tool = (Resolve-Path tools/h2-to-postgres/target).Path
docker run --rm --network <compose-network> `
  -e PG_JDBC_URL -e PG_USER -e PG_PASSWORD -e H2_TIMESTAMP_ZONE -e H2_USER -e H2_PASSWORD `
  --mount "type=bind,source=$backup,target=/backup,readonly" `
  --mount "type=bind,source=$tool,target=/migration,readonly" `
  eclipse-temurin:25-jre-noble java -jar /migration/h2-to-postgres.jar /backup/file-service-db.mv.db
```

Replace `<compose-network>` with the Compose project network name. The example assumes `file-service-db.mv.db` is directly inside the backup folder.

The source is opened with H2 read-only access and `IFEXISTS=TRUE`. The utility copies user IDs, existing BCrypt hashes and already disabled accounts. Any remaining plaintext or non-BCrypt passwords are converted to `!disabled`, matching the legacy application's schema initialization. The importer copies every file metadata row, including soft-deleted and temporary files, its owner ID, UUID, relative storage path, timestamps, and optional SHA-256 hash. It checks row counts and advances both identities above the highest imported IDs. Import and identity changes commit together. The tool refuses populated targets and rolls back on errors. It prints counts only on success.

## 4. Restore physical files

PostgreSQL contains metadata. The bytes remain in the upload directory.

For a host deployment, copy the **contents** of the backed-up upload directory to a new, empty configured `FILE_SERVICE_STORAGE_BASE_DIR`. Preserve the directory hierarchy and filenames.

For Compose, first start the backend once to initialize the named `uploaded_files` volume, then stop the backend before restoring. Identify the actual volume name from `docker volume ls` and use an empty destination. For example, from the repository root:

```powershell
$filesBackup = "C:/backups/file-service-data/files"
$destinationVolume = "<compose-project>_uploaded_files"
docker run --rm --user root `
  --mount "type=bind,source=$filesBackup,target=/backup,readonly" `
  --mount "type=volume,source=$destinationVolume,target=/restore" `
  postgres:18-bookworm sh -ec 'test -z "$(ls -A /restore)" && cp -a /backup/. /restore/ && chown -R 10001:10001 /restore'
```

The empty-volume check prevents overwriting existing uploads. On any copy error, preserve the backup and investigate the partial destination before restarting. Check the destination file counts and available SHA-256 hashes against the backup. Restart the backend and frontend, verify login with an existing BCrypt account, list and download known files, then register a new account and upload a file to verify the advanced identities. Keep the backups until migration is independently verified.

## Integration test

The opt-in migration regression test requires a **fresh disposable PostgreSQL database**. With its JDBC URL and credentials in `MIGRATION_TEST_PG_URL`, `MIGRATION_TEST_PG_USER` and `MIGRATION_TEST_PG_PASSWORD`, run `mvn -f tools/h2-to-postgres/pom.xml clean verify`. The test creates synthetic data and schema tables. It checks rollback, read-only source integrity, passwords, identifiers, soft deletion, timezone conversion, nonempty target rejection and identity advancement. Without these test variables, the integration test is skipped.
