package com.fileservice.file.service.impl;

import com.fileservice.auth.dao.UserDao;
import com.fileservice.auth.pojo.entity.User;
import com.fileservice.common.exception.BusinessException;
import com.fileservice.file.dao.FileDao;
import com.fileservice.file.pojo.dto.FileListItemResponse;
import com.fileservice.file.pojo.dto.FileMetadataResponse;
import com.fileservice.file.pojo.dto.FileUploadResult;
import com.fileservice.file.pojo.entity.FileEntity;
import com.fileservice.file.service.FileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Default implementation of {@link FileService} that stores files on the local
 * filesystem and persists metadata in the {@code files} table.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl implements FileService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "PNG", "JPEG", "JPG", "DOCX", "PDF", "XLSX"
    );

    private final FileDao fileDao;
    private final UserDao userDao;

    /**
     * Root directory where uploaded files are stored.
     * <p>
     * Example: {@code ./data/files}
     */
    @Value("${file-service.storage.base-dir:${file-storage.root-directory:./data/files}}")
    private String rootDirectory;

    @Transactional
    @Override
    public FileUploadResult uploadFile(Long ownerId, MultipartFile multipartFile) {
        if (multipartFile.isEmpty()) {
            throw new BusinessException("Uploaded file must not be empty");
        }

        User owner = userDao.findById(ownerId)
                .orElseThrow(() -> new BusinessException("Owner not found"));

        String originalFilename = sanitizeFilename(multipartFile.getOriginalFilename());
        String extension = resolveExtension(originalFilename);
        long sizeBytes = multipartFile.getSize();

        // =========================
        // Service-level validation
        // =========================
        validateFile(extension, sizeBytes);

        String publicId = UUID.randomUUID().toString();
        String storedName = publicId + "." + extension.toLowerCase(Locale.ROOT);
        String contentType = multipartFile.getContentType() != null
                ? multipartFile.getContentType()
                : "application/octet-stream";

        // Build storage path: yyyy/MM/dd/<ext>/<first-letter>/<uuid.ext>
        String storagePath = buildStoragePath(extension, storedName);

        Path target = storeFile(multipartFile, storagePath, "Failed to store file on disk");

        FileEntity entity = new FileEntity();
        entity.setPublicId(publicId);
        entity.setOwner(owner);
        entity.setOriginalName(originalFilename != null ? originalFilename : storedName);
        entity.setStoredName(storedName);
        entity.setExtension(extension.toUpperCase(Locale.ROOT));
        entity.setContentType(contentType);
        entity.setSizeBytes(sizeBytes);
        entity.setStoragePath(storagePath);
        entity.setTemp(false);
        entity.setExpiresAt(null);
        entity.setSha256Hash(null);

        FileEntity saved = saveFile(entity, target, null);

        return FileUploadResult.builder()
                .publicId(saved.getPublicId())
                .originalName(saved.getOriginalName())
                .extension(saved.getExtension())
                .sizeBytes(saved.getSizeBytes())
                .storagePath(saved.getStoragePath())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FileListItemResponse> listFiles(Long ownerId) {
        return fileDao.findByOwnerIdAndDeletedAtIsNullOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(this::toListItem)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public FileMetadataResponse getFileMetadata(String publicId, Long ownerId) {
        FileEntity entity = fileDao.findByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "File not found"));

        if (!entity.getOwner().getId().equals(ownerId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "File not found");
        }
        return toMetadata(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadFileAsResource(String publicId, Long ownerId) {
        FileEntity entity = fileDao.findByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "File not found"));

        // Ownership check
        if (!entity.getOwner().getId().equals(ownerId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "You are not allowed to access this file");
        }

        try {
            Path filePath = resolveStoragePath(entity.getStoragePath());
            Resource resource = new UrlResource(filePath.toUri());
            
            if (Files.isRegularFile(filePath) && resource.isReadable()) {
                return resource;
            } else {
                throw new BusinessException(HttpStatus.NOT_FOUND, "File not found on disk or not readable");
            }
        } catch (IOException e) {
            log.error("Failed to load file as resource: {}", e.getMessage());
            throw new BusinessException("Failed to load file as resource");
        }
    }

    @Override
    @Transactional
    public FileUploadResult updateFile(String publicId, Long ownerId, MultipartFile multipartFile) {
        if (multipartFile.isEmpty()) {
            throw new BusinessException("Uploaded file must not be empty");
        }

        // Serialize updates and deletes for this file while the transaction is open.
        FileEntity existingFile = fileDao.findForUpdateByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "File not found"));

        // Ownership check
        if (!existingFile.getOwner().getId().equals(ownerId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "You are not allowed to update this file");
        }

        String originalFilename = sanitizeFilename(multipartFile.getOriginalFilename());
        String extension = resolveExtension(originalFilename);
        long sizeBytes = multipartFile.getSize();

        // Validate new file
        validateFile(extension, sizeBytes);

        Path oldFilePath = resolveStoragePath(existingFile.getStoragePath());

        // Use a new physical name so the previous content survives a failed replacement.
        String storedName = UUID.randomUUID() + "." + extension.toLowerCase(Locale.ROOT);
        String contentType = multipartFile.getContentType() != null
                ? multipartFile.getContentType()
                : "application/octet-stream";
        String storagePath = buildStoragePath(extension, storedName);
        Path target = storeFile(multipartFile, storagePath, "Failed to store updated file on disk");

        // Update entity
        existingFile.setOriginalName(originalFilename != null ? originalFilename : storedName);
        existingFile.setStoredName(storedName);
        existingFile.setExtension(extension.toUpperCase(Locale.ROOT));
        existingFile.setContentType(contentType);
        existingFile.setSizeBytes(sizeBytes);
        existingFile.setStoragePath(storagePath);
        existingFile.setSha256Hash(null); // Reset hash as content changed

        FileEntity updated = saveFile(existingFile, target, oldFilePath);

        return FileUploadResult.builder()
                .publicId(updated.getPublicId())
                .originalName(updated.getOriginalName())
                .extension(updated.getExtension())
                .sizeBytes(updated.getSizeBytes())
                .storagePath(updated.getStoragePath())
                .build();
    }

    @Override
    @Transactional
    public void deleteFile(Long ownerId, String publicId) {
        FileEntity entity = fileDao.findForUpdateByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "File not found"));

        if (!entity.getOwner().getId().equals(ownerId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "You are not allowed to delete this file");
        }

        entity.setDeletedAt(Instant.now());
        fileDao.save(entity);
        // Physical delete can be implemented later if required
    }

    private Path resolveStoragePath(String storagePath) {
        Path root = Path.of(rootDirectory).toAbsolutePath().normalize();
        Path relative = Path.of(storagePath);
        Path resolved = root.resolve(relative).normalize();
        if (relative.isAbsolute() || !resolved.startsWith(root) || resolved.equals(root)) {
            throw new BusinessException("Invalid file storage path");
        }

        // Reject symlinks within the configured root so stored paths cannot escape it.
        Path current = root;
        for (Path component : root.relativize(resolved)) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) {
                throw new BusinessException("Invalid file storage path");
            }
        }
        return resolved;
    }

    private Path storeFile(MultipartFile file, String storagePath, String errorMessage) {
        Path target = resolveStoragePath(storagePath);
        boolean created = false;
        try {
            Files.createDirectories(target.getParent());
            Files.createFile(target);
            created = true;
            file.transferTo(target);
            return target;
        } catch (IOException | RuntimeException ex) {
            if (created) {
                deleteStoredFile(target);
            }
            log.error(errorMessage, ex);
            throw new BusinessException(errorMessage, ex);
        }
    }

    private FileEntity saveFile(FileEntity entity, Path target, Path previous) {
        try {
            FileEntity saved = fileDao.save(entity);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            deleteStoredFile(previous);
                        } else if (status == STATUS_ROLLED_BACK) {
                            deleteStoredFile(target);
                        }
                    }
                });
            } else {
                deleteStoredFile(previous);
            }
            return saved;
        } catch (RuntimeException ex) {
            deleteStoredFile(target);
            throw ex;
        }
    }

    private void deleteStoredFile(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException | SecurityException ex) {
            log.warn("Could not remove stored file {}", path, ex);
        }
    }

    private String sanitizeFilename(String filename) {
        if (filename == null) {
            return null;
        }
        String basename = filename.replace('\\', '/');
        basename = basename.substring(basename.lastIndexOf('/') + 1)
                .replaceAll("[\\p{Cntrl}]", "_");
        if (basename.length() > 255) {
            throw new BusinessException("File name exceeds 255 characters");
        }
        return basename;
    }

    // =====================
    // Validation helpers
    // =====================

    /**
     * Validates file size and extension.
     */
    private void validateFile(String extension, long sizeBytes) {
        if (sizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException("File size exceeds the maximum limit of 5 MB");
        }

        String extUpper = extension.toUpperCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(extUpper)) {
            throw new BusinessException("File extension '" + extension + "' is not allowed");
        }
    }

    // =====================
    // Mapping helpers
    // =====================

    private FileListItemResponse toListItem(FileEntity entity) {
        return FileListItemResponse.builder()
                .publicId(entity.getPublicId())
                .originalName(entity.getOriginalName())
                .extension(entity.getExtension())
                .contentType(entity.getContentType())
                .sizeBytes(entity.getSizeBytes())
                .createdAt(entity.getCreatedAt())
                .temp(entity.isTemp())
                .build();
    }

    private FileMetadataResponse toMetadata(FileEntity entity) {
        return FileMetadataResponse.builder()
                .publicId(entity.getPublicId())
                .originalName(entity.getOriginalName())
                .storedName(entity.getStoredName())
                .extension(entity.getExtension())
                .contentType(entity.getContentType())
                .sizeBytes(entity.getSizeBytes())
                .storagePath(entity.getStoragePath())
                .sha256Hash(entity.getSha256Hash())
                .temp(entity.isTemp())
                .expiresAt(entity.getExpiresAt())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .deletedAt(entity.getDeletedAt())
                .build();
    }

    // =====================
    // Utility helpers
    // =====================

    /**
     * Resolves the file extension from the original filename.
     */
    private String resolveExtension(String originalFilename) {
        if (originalFilename == null || !originalFilename.contains(".")) {
            return "BIN";
        }
        String ext = originalFilename.substring(originalFilename.lastIndexOf('.') + 1);
        return ext.isEmpty() ? "BIN" : ext;
    }

    /**
     * Builds a relative storage path according to the agreed folder structure:
     * {@code yyyy/MM/dd/<ext-lowercase>/<first-letter-upper>/<storedName>}.
     */
    private String buildStoragePath(String extension, String storedName) {
        LocalDate today = LocalDate.now();
        String extLower = extension.toLowerCase(Locale.ROOT);
        char firstLetter = Character.toUpperCase(storedName.charAt(0));

        return String.format(
                "%04d/%02d/%02d/%s/%c/%s",
                today.getYear(),
                today.getMonthValue(),
                today.getDayOfMonth(),
                extLower,
                firstLetter,
                storedName
        );
    }
}
