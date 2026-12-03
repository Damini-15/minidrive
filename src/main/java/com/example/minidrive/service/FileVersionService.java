package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.VersionDto;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileVersion;
import com.example.minidrive.entity.Permission;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.FileRepository;
import com.example.minidrive.repository.FileVersionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * File version history with three limits that stop it wasting storage:
 * only the newest few versions are kept, old versions count towards the user's quota,
 * and an upload whose content (SHA-256) is already stored is not saved again.
 */
@Service
public class FileVersionService {

    /** Versions kept per file, including the current one. */
    @Value("${app.versions.max:3}")
    private int maxVersions;

    private final FileService fileService;
    private final FileRepository files;
    private final FileVersionRepository versions;
    private final S3Service s3Service;
    private final StorageService storageService;
    private final FileTextService fileTextService;
    private final ActivityService activityService;

    public FileVersionService(FileService fileService, FileRepository files, FileVersionRepository versions,
                              S3Service s3Service, StorageService storageService,
                              FileTextService fileTextService, ActivityService activityService) {
        this.fileService = fileService;
        this.files = files;
        this.versions = versions;
        this.s3Service = s3Service;
        this.storageService = storageService;
        this.fileTextService = fileTextService;
        this.activityService = activityService;
    }

    private File ownedActive(Long fileId, User user) {
        File file = fileService.accessible(fileId, user, Permission.OWNER);
        if (Boolean.TRUE.equals(file.getIsDeleted())) {
            throw ApiException.badRequest("File is in the trash");
        }
        return file;
    }

    /** The current version first, then older ones. */
    public List<VersionDto> list(Long fileId, String email) {
        File file = ownedActive(fileId, fileService.user(email));
        List<VersionDto> result = new ArrayList<>();
        result.add(new VersionDto(null, file.getVersion(), size(file), iso(contentDate(file)), true));
        versions.findByFileIdOrderByVersionNoDesc(fileId).forEach(v -> result.add(
                new VersionDto(v.getId(), v.getVersionNo(), v.getFileSize(), iso(v.getUploadedAt()), false)));
        return result;
    }

    public int addVersion(Long fileId, String email, MultipartFile upload) throws IOException {
        User user = fileService.user(email);
        File file = ownedActive(fileId, user);

        fileService.validateUpload(upload, upload == null ? "" : upload.getOriginalFilename());
        String ext = FileKind.extension(file.getFileName());
        if (!FileKind.extension(upload.getOriginalFilename()).equals(ext)) {
            throw ApiException.badRequest("A new version must also be a ." + ext + " file");
        }

        byte[] bytes = upload.getBytes();
        String hash = FileService.sha256(bytes);

        // limit 3: identical content is never stored twice
        String currentHash = file.getContentHash() != null ? file.getContentHash()
                : FileService.sha256(s3Service.downloadFile(file.getFilePath()));
        if (hash.equals(currentHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "This is identical to the current version, so nothing was saved");
        }
        List<FileVersion> older = versions.findByFileIdOrderByVersionNoDesc(fileId);
        older.stream().filter(v -> Objects.equals(v.getContentHash(), hash)).findFirst().ifPresent(v -> {
            throw new ApiException(HttpStatus.CONFLICT,
                    "This is identical to version " + v.getVersionNo() + ". Use Restore instead");
        });

        // limit 2: versions count towards the quota (the one about to be dropped frees its space)
        long freed = older.stream().skip(Math.max(0, maxVersions - 2)).mapToLong(FileVersion::getFileSize).sum();
        if (maxVersions <= 1) {
            freed += size(file);
        }
        if (storageService.usedBytes(user) + upload.getSize() - freed > storageService.quotaBytes()) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Storage quota exceeded. Free up space by emptying the trash");
        }

        String key = s3Service.uploadFile(upload, user.getId(), file.getFileName());
        keepCurrentAsOld(file, currentHash);
        file.setFilePath(key);
        file.setFileSize(upload.getSize());
        file.setContentHash(hash);
        file.setVersion(file.getVersion() + 1);
        file.setContentUpdatedAt(new Date());
        files.save(file);

        prune(fileId); // limit 1: keep only the newest versions
        fileTextService.index(file.getId(), file.getFileName(), bytes);
        activityService.log(user, "UPLOAD", file.getFileName(), "version " + file.getVersion());
        return file.getVersion();
    }

    /** Makes an older version current again. It swaps places, so no extra storage is used. */
    public int restore(Long fileId, Long versionId, String email) {
        User user = fileService.user(email);
        File file = ownedActive(fileId, user);
        FileVersion chosen = version(fileId, versionId);
        byte[] bytes = s3Service.downloadFile(chosen.getFilePath());

        keepCurrentAsOld(file, file.getContentHash());
        file.setFilePath(chosen.getFilePath());
        file.setFileSize(chosen.getFileSize());
        file.setContentHash(chosen.getContentHash());
        file.setVersion(file.getVersion() + 1);
        file.setContentUpdatedAt(new Date());
        files.save(file);
        versions.delete(chosen); // its S3 object is now the current file, so it is not removed

        fileTextService.index(file.getId(), file.getFileName(), bytes);
        activityService.log(user, "RESTORE", file.getFileName(), "version " + chosen.getVersionNo());
        return file.getVersion();
    }

    public FileService.Content download(Long fileId, Long versionId, String email) {
        File file = ownedActive(fileId, fileService.user(email));
        return new FileService.Content(file, s3Service.downloadFile(version(fileId, versionId).getFilePath()));
    }

    private FileVersion version(Long fileId, Long versionId) {
        return versions.findById(versionId)
                .filter(v -> v.getFile().getId().equals(fileId))
                .orElseThrow(() -> ApiException.notFound("Version not found"));
    }

    private void keepCurrentAsOld(File file, String hash) {
        FileVersion old = new FileVersion();
        old.setFile(file);
        old.setVersionNo(file.getVersion());
        old.setFilePath(file.getFilePath());
        old.setFileSize(size(file));
        old.setContentHash(hash);
        old.setUploadedAt(contentDate(file));
        versions.save(old);
    }

    private void prune(Long fileId) {
        versions.findByFileIdOrderByVersionNoDesc(fileId).stream()
                .skip(Math.max(0, maxVersions - 1))
                .forEach(v -> {
                    s3Service.deleteFile(v.getFilePath());
                    versions.delete(v);
                });
    }

    private static long size(File file) {
        return file.getFileSize() == null ? 0 : file.getFileSize();
    }

    private static Date contentDate(File file) {
        return file.getContentUpdatedAt() != null ? file.getContentUpdatedAt() : file.getCreatedAt();
    }

    private static String iso(Date date) {
        return date == null ? null : date.toInstant().toString();
    }
}
