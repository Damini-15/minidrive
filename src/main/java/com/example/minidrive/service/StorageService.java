package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.Bucket;
import com.example.minidrive.dto.Dtos.StorageStats;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileShare;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.FileRepository;
import com.example.minidrive.repository.FileShareRepository;
import com.example.minidrive.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class StorageService {

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("images", "Images");
        LABELS.put("pdf", "PDFs");
        LABELS.put("word", "Word documents");
        LABELS.put("other", "Other");
    }

    private final FileRepository fileRepository;
    private final FileShareRepository fileShareRepository;
    private final UserRepository userRepository;
    private final com.example.minidrive.repository.FileVersionRepository versionRepository;

    @Value("${app.storage.quota-bytes}")
    private long quotaBytes;

    public StorageService(
            FileRepository fileRepository,
            FileShareRepository fileShareRepository,
            UserRepository userRepository,
            com.example.minidrive.repository.FileVersionRepository versionRepository) {
        this.fileRepository = fileRepository;
        this.fileShareRepository = fileShareRepository;
        this.userRepository = userRepository;
        this.versionRepository = versionRepository;
    }

    public long quotaBytes() {
        return quotaBytes;
    }

    /** Bytes used, including files still in the trash and older versions. */
    public long usedBytes(User user) {
        return fileRepository.findByUserId(user.getId()).stream()
                .mapToLong(f -> f.getFileSize() == null ? 0 : f.getFileSize())
                .sum() + versionRepository.totalSizeOf(user.getId());
    }

    public StorageStats stats(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.notFound("User not found"));

        List<File> all = fileRepository.findByUserId(user.getId());
        List<File> active = all.stream().filter(f -> !Boolean.TRUE.equals(f.getIsDeleted())).toList();
        List<File> trashed = all.stream().filter(f -> Boolean.TRUE.equals(f.getIsDeleted())).toList();

        long versionBytes = versionRepository.totalSizeOf(user.getId());
        long used = all.stream().mapToLong(this::size).sum() + versionBytes;
        long trashBytes = trashed.stream().mapToLong(this::size).sum();

        Map<String, List<File>> byKind = active.stream()
                .collect(Collectors.groupingBy(f -> FileKind.of(f.getFileName())));
        List<Bucket> breakdown = LABELS.entrySet().stream()
                .map(e -> {
                    List<File> files = byKind.getOrDefault(e.getKey(), List.of());
                    return new Bucket(e.getKey(), e.getValue(), files.size(),
                            files.stream().mapToLong(this::size).sum());
                })
                .toList();

        long sharedByMe = fileShareRepository.findByFileUserId(user.getId()).stream()
                .filter(s -> !Boolean.TRUE.equals(s.getFile().getIsDeleted()))
                .map(s -> s.getFile().getId())
                .distinct()
                .count();
        long sharedWithMe = fileShareRepository.findBySharedWithUserId(user.getId()).stream()
                .map(FileShare::getFile)
                .filter(f -> !Boolean.TRUE.equals(f.getIsDeleted()))
                .count();

        long remaining = Math.max(0, quotaBytes - used);
        double percent = quotaBytes == 0 ? 0 : Math.min(100.0, used * 100.0 / quotaBytes);

        return new StorageStats(active.size(), used, quotaBytes, remaining, percent,
                trashed.size(), trashBytes, versionBytes, sharedByMe, sharedWithMe, breakdown);
    }

    private long size(File file) {
        return file.getFileSize() == null ? 0 : file.getFileSize();
    }
}
