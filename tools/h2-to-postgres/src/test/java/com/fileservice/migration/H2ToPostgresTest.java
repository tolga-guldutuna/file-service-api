package com.fileservice.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class H2ToPostgresTest {
    private static final String HASH = "$2a$10$" + "A".repeat(53);
    @TempDir
    Path temporaryDirectory;

    @Test
    void importsAndValidatesMetadataAndRejectsNonemptyTarget() throws Exception {
        String targetUrl = System.getenv("MIGRATION_TEST_PG_URL");
        assumeTrue(targetUrl != null, "Requires a fresh, disposable PostgreSQL database");
        String sourceUrl = "jdbc:h2:file:" + temporaryDirectory.resolve("legacy");
        Path sourceFile = temporaryDirectory.resolve("legacy.mv.db");
        String schema = Files.readString(Path.of("../../src/main/resources/db/migration/V1__initial_schema.sql"));

        try (Connection source = DriverManager.getConnection(sourceUrl, "sa", "");
             Statement statement = source.createStatement()) {
            statement.execute(schema.replace("TIMESTAMP WITH TIME ZONE", "TIMESTAMP"));
            statement.execute("ALTER TABLE files ALTER COLUMN expires_at TIMESTAMP WITH TIME ZONE");
            statement.execute("ALTER TABLE files ALTER COLUMN updated_at TIMESTAMP WITH TIME ZONE");
            statement.execute("INSERT INTO users VALUES (15, 'a@example.test', '" + HASH + "'), "
                    + "(90, 'b@example.test', '!disabled'), (91, 'c@example.test', 'old plaintext')");
            statement.execute("""
                    INSERT INTO files VALUES (
                        240, '00000000-0000-0000-0000-000000000001', 15, 'a.pdf', 'stored.pdf',
                        'PDF', 'application/pdf', 17, '2026/12/23/pdf/S/stored.pdf', NULL,
                        TRUE, TIMESTAMP WITH TIME ZONE '2026-12-24 03:12:00-05:00', TIMESTAMP '2026-12-23 01:30:05.123456',
                        TIMESTAMP WITH TIME ZONE '2026-12-23 02:00:05.654321+00:00', TIMESTAMP '2026-12-23 03:22:00'
                    )
                    """);
            statement.execute("ALTER TABLE files DROP CONSTRAINT ck_files_allowed_extension");
            statement.execute("UPDATE files SET extension = 'INVALID'");
        }

        try (Connection target = DriverManager.getConnection(targetUrl,
                System.getenv("MIGRATION_TEST_PG_USER"), System.getenv("MIGRATION_TEST_PG_PASSWORD"));
             Statement statement = target.createStatement()) {
            // Create tables in a new disposable database; existing tables cause failure.
            statement.execute(schema);
            statement.execute("""
                    CREATE TABLE flyway_schema_history (version VARCHAR(50), success BOOLEAN);
                    INSERT INTO flyway_schema_history VALUES ('1', TRUE)
                    """);

            try (Connection source = DriverManager.getConnection(sourceUrl + ";IFEXISTS=TRUE;ACCESS_MODE_DATA=r", "sa", "")) {
                assertThrows(SQLException.class,
                        () -> H2ToPostgres.migrate(source, target, ZoneId.of("UTC")));
                try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM users")) {
                    assertTrue(rows.next());
                    assertEquals(0, rows.getInt(1));
                }
            }

            target.rollback();
            try (Connection writableSource = DriverManager.getConnection(sourceUrl, "sa", "");
                 Statement repair = writableSource.createStatement()) {
                repair.execute("UPDATE files SET extension = 'PDF'");
            }
            byte[] before = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(sourceFile));
            try (Connection source = DriverManager.getConnection(sourceUrl + ";IFEXISTS=TRUE;ACCESS_MODE_DATA=r", "sa", "")) {
                assertEquals(new H2ToPostgres.MigrationResult(3, 1, 1),
                        H2ToPostgres.migrate(source, target, ZoneId.of("Europe/Istanbul")));
                try (ResultSet rows = statement.executeQuery("SELECT id, password FROM users ORDER BY id")) {
                    assertTrue(rows.next());
                    assertEquals(15, rows.getInt(1));
                    assertEquals(HASH, rows.getString(2));
                    assertTrue(rows.next());
                    assertEquals("!disabled", rows.getString(2));
                    assertTrue(rows.next());
                    assertEquals("!disabled", rows.getString(2));
                }
                try (ResultSet rows = statement.executeQuery("SELECT * FROM files")) {
                    assertTrue(rows.next());
                    assertEquals(240, rows.getLong("id"));
                    assertEquals(15, rows.getLong("owner_id"));
                    assertEquals("00000000-0000-0000-0000-000000000001", rows.getString("public_id"));
                    assertEquals("2026/12/23/pdf/S/stored.pdf", rows.getString("storage_path"));
                    assertEquals("stored.pdf", rows.getString("stored_name"));
                    assertEquals(17, rows.getLong("size_bytes"));
                    assertTrue(rows.getBoolean("is_temp"));
                    assertNull(rows.getString("sha256_hash"));
                    assertEquals(OffsetDateTime.parse("2026-12-22T22:30:05.123456Z"), rows.getObject("created_at", OffsetDateTime.class));
                    assertEquals(OffsetDateTime.parse("2026-12-24T08:12:00Z"), rows.getObject("expires_at", OffsetDateTime.class));
                    assertEquals(OffsetDateTime.parse("2026-12-23T00:22:00Z"), rows.getObject("deleted_at", OffsetDateTime.class));
                    assertEquals(OffsetDateTime.parse("2026-12-23T02:00:05.654321Z"), rows.getObject("updated_at", OffsetDateTime.class));
                }
                assertThrows(H2ToPostgres.MigrationFailure.class,
                        () -> H2ToPostgres.migrate(source, target, ZoneId.of("UTC")));
            }
            assertArrayEquals(before, MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(sourceFile)));

            try (ResultSet rows = statement.executeQuery("""
                    INSERT INTO users (email, password) VALUES ('d@example.test', '!disabled') RETURNING id
                    """)) {
                assertTrue(rows.next());
                assertEquals(92, rows.getLong(1));
            }
            try (ResultSet rows = statement.executeQuery("""
                    INSERT INTO files (public_id, owner_id, original_name, stored_name, extension, content_type,
                                       size_bytes, storage_path)
                    VALUES ('00000000-0000-0000-0000-000000000002', 92, 'b.pdf', 'b.pdf', 'PDF',
                            'application/pdf', 17, 'b.pdf') RETURNING id
                    """)) {
                assertTrue(rows.next());
                assertEquals(241, rows.getLong(1));
            }
            target.rollback();
        }
    }
}
