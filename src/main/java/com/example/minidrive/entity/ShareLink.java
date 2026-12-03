package com.example.minidrive.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;

/** A public link to one file. Anyone holding the token can open it until it expires or is disabled. */
@Getter
@Setter
@Entity
@Table(name = "share_links")
public class ShareLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String token;

    @ManyToOne
    @JoinColumn(name = "file_id", nullable = false)
    private File file;

    /** BCrypt hash, or null when the link has no password. */
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "expires_at", nullable = false)
    private Date expiresAt;

    @Column(name = "created_at", nullable = false)
    private Date createdAt = new Date();

    @Column(name = "open_count", nullable = false)
    private long openCount;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private Date lockedUntil;
}
