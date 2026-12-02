package com.example.minidrive.repository;

import com.example.minidrive.entity.File;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FileRepository extends JpaRepository<File, Long> {

    List<File> findByUserIdAndIsDeletedFalse(Long userId);

    java.util.Optional<File> findFirstByUserIdAndContentHashAndIsDeletedFalse(Long userId, String contentHash);

    List<File> findByUserIdAndIsDeletedTrue(Long userId);

    /** Trashed files that were deleted before the given moment (used by the auto-purge job). */
    List<File> findByIsDeletedTrueAndDeletedAtBefore(java.util.Date cutoff);

    List<File> findByUserId(Long userId);

    List<File> findByFolderId(Long folderId);
}
