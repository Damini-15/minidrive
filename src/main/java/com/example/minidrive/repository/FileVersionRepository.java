package com.example.minidrive.repository;

import com.example.minidrive.entity.FileVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FileVersionRepository extends JpaRepository<FileVersion, Long> {

    List<FileVersion> findByFileIdOrderByVersionNoDesc(Long fileId);

    /** Space taken by older versions of all of a user's files. */
    @Query("select coalesce(sum(v.fileSize), 0) from FileVersion v where v.file.user.id = :userId")
    long totalSizeOf(@Param("userId") Long userId);
}
