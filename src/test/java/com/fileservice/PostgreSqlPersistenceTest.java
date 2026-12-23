package com.fileservice;

import com.fileservice.auth.dao.UserDao;
import com.fileservice.auth.pojo.entity.User;
import com.fileservice.file.dao.FileDao;
import com.fileservice.file.pojo.entity.FileEntity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// The supplied URL must refer to an isolated test database.
@EnabledIfEnvironmentVariable(named = "FILE_SERVICE_POSTGRES_TEST_URL", matches = ".+")
@SpringBootTest(properties = {
        "spring.datasource.url=${FILE_SERVICE_POSTGRES_TEST_URL}",
        "spring.datasource.username=${FILE_SERVICE_POSTGRES_TEST_USERNAME:fileservice}",
        "spring.datasource.password=${FILE_SERVICE_POSTGRES_TEST_PASSWORD:}",
        "file-service.security.jwt.secret=VGhpcyBpcyBhIHRlc3Qtb25seSBKV1Qgc2lnbmluZyBrZXku"
})
@Transactional
class PostgreSqlPersistenceTest {

    @Autowired
    private UserDao users;

    @Autowired
    private FileDao files;

    @Autowired
    private EntityManager entityManager;

    @Test
    void roundTripsIdentityHashAndUtcTimestamps() {
        User owner = users.saveAndFlush(new User(null, UUID.randomUUID() + "@example.test", "!disabled"));
        FileEntity file = newFile(owner);
        Instant expiration = Instant.parse("2030-06-15T09:30:45.123456Z");
        file.setExpiresAt(expiration);
        files.saveAndFlush(file);
        Long id = file.getId();
        entityManager.clear();

        FileEntity stored = files.findById(id).orElseThrow();
        assertThat(owner.getId()).isPositive();
        assertThat(id).isPositive();
        assertThat(stored.getOwner().getId()).isEqualTo(owner.getId());
        assertThat(stored.getSha256Hash()).isEqualTo("a".repeat(64));
        assertThat(stored.getExpiresAt()).isEqualTo(expiration);
        assertThat(stored.getCreatedAt()).isCloseTo(Instant.now(), within(30, ChronoUnit.SECONDS));
        assertThat(files.findByOwnerIdAndDeletedAtIsNullOrderByCreatedAtDesc(owner.getId()))
                .extracting(FileEntity::getId).containsExactly(id);

        stored.setDeletedAt(Instant.now());
        files.saveAndFlush(stored);
        assertThat(files.findByPublicIdAndDeletedAtIsNull(stored.getPublicId())).isEmpty();
    }

    @Test
    void rejectsFileExceedingDatabaseSizeLimit() {
        User owner = users.saveAndFlush(new User(null, UUID.randomUUID() + "@example.test", "!disabled"));
        FileEntity file = newFile(owner);
        file.setSizeBytes(5L * 1024 * 1024 + 1);
        assertThatThrownBy(() -> files.saveAndFlush(file))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private FileEntity newFile(User owner) {
        FileEntity file = new FileEntity();
        file.setOwner(owner);
        file.setPublicId(UUID.randomUUID().toString());
        file.setOriginalName("test.pdf");
        file.setStoredName("test.pdf");
        file.setExtension("PDF");
        file.setContentType("application/pdf");
        file.setSizeBytes(5L * 1024 * 1024);
        file.setStoragePath("test/test.pdf");
        file.setSha256Hash("a".repeat(64));
        return file;
    }
}
