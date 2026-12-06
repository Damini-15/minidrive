package com.example.minidrive.entity;

import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.Length;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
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

    // LONG32 = unlimited text: MySQL creates LONGTEXT, PostgreSQL creates TEXT
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(name = "content", nullable = false, length = Length.LONG32)
    private String content;
}
