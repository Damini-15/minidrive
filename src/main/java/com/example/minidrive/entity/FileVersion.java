package com.example.minidrive.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;

/** An older copy of a file. The current copy stays in the files table. */
@Getter
@Setter
@Entity
@Table(name = "file_versions")
public class FileVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "file_id", nullable = false)
    private File file;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "file_path", nullable = false)
    private String filePath;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "uploaded_at")
    private Date uploadedAt;
}
