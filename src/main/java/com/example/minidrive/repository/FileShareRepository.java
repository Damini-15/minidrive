package com.example.minidrive.repository;

import com.example.minidrive.entity.FileShare;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FileShareRepository extends JpaRepository<FileShare, Long> {

    List<FileShare> findBySharedWithUserId(Long userId);

    List<FileShare> findByFileId(Long fileId);

    List<FileShare> findByFileUserId(Long ownerId);

    @org.springframework.data.jpa.repository.Query(
            "select s from FileShare s where s.file.user.id = :userId or s.sharedBy.id = :userId")
    List<FileShare> findGivenBy(@org.springframework.data.repository.query.Param("userId") Long userId);

    Optional<FileShare> findByFileIdAndSharedWithUserId(
            Long fileId,
            Long userId
    );
}
