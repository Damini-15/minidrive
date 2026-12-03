package com.example.minidrive.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * Text read out of a PDF or Word file, used by search. Kept apart from the files table so that
 * ordinary file listings never load it into memory.
 */
@Getter
@Setter
@Entity
@Table(name = "file_texts")
public class FileText {

    @Id
    @Column(name = "file_id")
    private Long fileId;

    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;
}
