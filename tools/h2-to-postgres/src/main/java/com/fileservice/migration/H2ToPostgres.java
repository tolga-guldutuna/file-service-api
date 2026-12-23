package com.fileservice.migration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Pattern;

public final class H2ToPostgres {
    private static final Pattern BCRYPT = Pattern.compile(
            "^\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}$");
    private static final String FILE_COLUMNS = """
            id, public_id, owner_id, original_name, stored_name, extension,
            content_type, size_bytes, storage_path, sha256_hash, is_temp,
            expires_at, created_at, updated_at, deleted_at
            """;

    private H2ToPostgres() {}

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java -jar h2-to-postgres.jar <backup.mv.db>");
            System.exit(1);
        }

        try {
            Path backup = Path.of(args[0]).toAbsolutePath().normalize();
            String sourcePath = backup.toString();
            if (!Files.isRegularFile(backup) || !sourcePath.endsWith(".mv.db") || sourcePath.contains(";")) {
                throw new MigrationFailure("Provide an existing backed-up H2 .mv.db file.");
            }
            String sourceUrl = "jdbc:h2:file:" + sourcePath.substring(0, sourcePath.length() - 6)
                    + ";IFEXISTS=TRUE;ACCESS_MODE_DATA=r;MODE=PostgreSQL";
            String targetUrl = requiredEnv("PG_JDBC_URL");
            if (!targetUrl.startsWith("jdbc:postgresql:")) {
                throw new MigrationFailure("PG_JDBC_URL must be a PostgreSQL JDBC URL.");
            }
            ZoneId sourceZone = ZoneId.of(System.getenv().getOrDefault("H2_TIMESTAMP_ZONE", "UTC"));

            try (Connection source = DriverManager.getConnection(sourceUrl,
                    System.getenv().getOrDefault("H2_USER", "sa"),
                    System.getenv().getOrDefault("H2_PASSWORD", ""));
                 Connection target = DriverManager.getConnection(targetUrl,
                         requiredEnv("PG_USER"), requiredEnv("PG_PASSWORD"))) {
                MigrationResult result = migrate(source, target, sourceZone);
                System.out.printf("Committed %d users and %d files (%d legacy passwords disabled).%n",
                        result.users(), result.files(), result.disabledLegacyPasswords());
            }
        } catch (MigrationFailure failure) {
            System.err.println("Migration refused: " + failure.getMessage());
            System.exit(1);
        } catch (SQLException failure) {
            // Driver error details may contain rows, credentials or connection details.
            System.err.printf("Migration failed (SQL state %s). Check source and destination configuration.%n",
                    failure.getSQLState());
            System.exit(1);
        } catch (RuntimeException failure) {
            System.err.println("Migration failed. Check the path, credentials and H2_TIMESTAMP_ZONE.");
            System.exit(1);
        }
    }

    static MigrationResult migrate(Connection source, Connection target, ZoneId sourceZone) throws SQLException {
        source.setReadOnly(true);
        source.setAutoCommit(false);
        target.setAutoCommit(false);
        try {
            requireInitializedTarget(target);
            try (Statement statement = target.createStatement()) {
                statement.execute("LOCK TABLE public.users, public.files IN ACCESS EXCLUSIVE MODE");
            }
            if (count(target, "public.users") != 0 || count(target, "public.files") != 0) {
                throw new MigrationFailure("Target users and files must both be empty.");
            }

            long users = count(source, "users");
            long files = count(source, "files");
            long disabledLegacyPasswords = importUsers(source, target);
            importFiles(source, target, sourceZone);

            if (count(target, "public.users") != users || count(target, "public.files") != files) {
                throw new MigrationFailure("Source and destination row counts differ.");
            }
            restartIdentity(target, "users");
            restartIdentity(target, "files");
            target.commit();
            return new MigrationResult(users, files, disabledLegacyPasswords);
        } catch (SQLException | RuntimeException failure) {
            try {
                target.rollback();
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
    }

    private static void requireInitializedTarget(Connection target) throws SQLException {
        try (Statement statement = target.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT COUNT(*) FROM public.flyway_schema_history
                     WHERE version = '1' AND success = TRUE
                     """)) {
            if (!rows.next() || rows.getLong(1) != 1) {
                throw new MigrationFailure("Target must be initialized with Flyway V1.");
            }
        }
    }

    private static long count(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static long importUsers(Connection source, Connection target) throws SQLException {
        long disabled = 0;
        try (Statement query = source.createStatement();
             ResultSet rows = query.executeQuery("SELECT id, email, password FROM users");
             PreparedStatement insert = target.prepareStatement(
                     "INSERT INTO public.users (id, email, password) VALUES (?, ?, ?)")) {
            while (rows.next()) {
                String password = rows.getString("password");
                if (!BCRYPT.matcher(password).matches() && !password.equals("!disabled")) {
                    password = "!disabled";
                    disabled++;
                }
                insert.setLong(1, rows.getLong("id"));
                insert.setString(2, rows.getString("email"));
                insert.setString(3, password);
                insert.executeUpdate();
            }
        }
        return disabled;
    }

    private static void importFiles(Connection source, Connection target, ZoneId sourceZone) throws SQLException {
        try (Statement query = source.createStatement();
             ResultSet rows = query.executeQuery("SELECT " + FILE_COLUMNS + " FROM files");
             PreparedStatement insert = target.prepareStatement("INSERT INTO public.files (" + FILE_COLUMNS
                     + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            while (rows.next()) {
                insert.setLong(1, rows.getLong("id"));
                insert.setString(2, rows.getString("public_id"));
                insert.setLong(3, rows.getLong("owner_id"));
                insert.setString(4, rows.getString("original_name"));
                insert.setString(5, rows.getString("stored_name"));
                insert.setString(6, rows.getString("extension"));
                insert.setString(7, rows.getString("content_type"));
                insert.setLong(8, rows.getLong("size_bytes"));
                insert.setString(9, rows.getString("storage_path"));
                insert.setString(10, rows.getString("sha256_hash"));
                insert.setBoolean(11, rows.getBoolean("is_temp"));
                bindTimestamp(insert, 12, rows, "expires_at", sourceZone);
                bindTimestamp(insert, 13, rows, "created_at", sourceZone);
                bindTimestamp(insert, 14, rows, "updated_at", sourceZone);
                bindTimestamp(insert, 15, rows, "deleted_at", sourceZone);
                insert.executeUpdate();
            }
        }
    }

    private static void bindTimestamp(PreparedStatement insert, int parameter, ResultSet rows,
                                      String column, ZoneId zone) throws SQLException {
        int sourceType = rows.getMetaData().getColumnType(rows.findColumn(column));
        if (sourceType == Types.TIMESTAMP_WITH_TIMEZONE) {
            OffsetDateTime value = rows.getObject(column, OffsetDateTime.class);
            if (value == null) {
                insert.setNull(parameter, Types.TIMESTAMP_WITH_TIMEZONE);
            } else {
                insert.setObject(parameter, value.withOffsetSameInstant(ZoneOffset.UTC));
            }
            return;
        }
        if (sourceType != Types.TIMESTAMP) {
            throw new MigrationFailure("Unsupported legacy timestamp column type.");
        }
        LocalDateTime value = rows.getObject(column, LocalDateTime.class);
        if (value == null) {
            insert.setNull(parameter, Types.TIMESTAMP_WITH_TIMEZONE);
            return;
        }
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(value);
        if (offsets.size() != 1) {
            throw new MigrationFailure("Legacy timestamp falls in a time-zone gap or overlap.");
        }
        OffsetDateTime timestamp = value.atOffset(offsets.getFirst()).withOffsetSameInstant(ZoneOffset.UTC);
        insert.setObject(parameter, timestamp);
    }

    private static void restartIdentity(Connection target, String table) throws SQLException {
        long highestId;
        try (Statement statement = target.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT GREATEST(COALESCE(MAX(id), 0), 0) FROM public." + table)) {
            rows.next();
            highestId = rows.getLong(1);
        }
        long nextId = Math.addExact(highestId, 1);
        // RESTART is transactional in PostgreSQL, unlike setval().
        try (Statement statement = target.createStatement()) {
            statement.execute("ALTER TABLE public." + table + " ALTER COLUMN id RESTART WITH " + nextId);
        }
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new MigrationFailure("Set the " + name + " environment variable.");
        }
        return value;
    }

    record MigrationResult(long users, long files, long disabledLegacyPasswords) {}

    static final class MigrationFailure extends RuntimeException {
        MigrationFailure(String message) {
            super(message);
        }
    }
}
