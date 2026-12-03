package com.example.minidrive.dto;

import java.util.List;

/** Response shapes for the JSON API. Dates are ISO-8601 strings. */
public final class Dtos {

    private Dtos() {
    }

    public record FileDto(
            Long id,
            String name,
            String type,
            String kind,
            Long size,
            String createdAt,
            String deletedAt,
            String purgeAt,
            Long folderId,
            String ownerName,
            String ownerEmail,
            String permission,
            long sharedCount,
            Long shareId,
            boolean starred,
            int version,
            String snippet) {

        /** Copy of this file carrying the piece of text that matched a search. */
        public FileDto withSnippet(String text) {
            return new FileDto(id, name, type, kind, size, createdAt, deletedAt, purgeAt, folderId,
                    ownerName, ownerEmail, permission, sharedCount, shareId, starred, version, text);
        }
    }

    /** One outgoing share: a file I shared and who received it. */
    public record SharedByMeDto(Long shareId, FileDto file, UserDto sharedWith, String permission, String createdAt) {
    }

    public record LinkDto(Long id, String token, boolean hasPassword, String expiresAt, long openCount) {
    }

    public record PublicLinkDto(boolean passwordRequired, String name, Long size, String expiresAt) {
    }

    public record LinkRequest(Integer days, String password) {
    }

    public record LinkPasswordRequest(String password) {
    }

    public record NotificationDto(Long id, String message, boolean read, String createdAt) {
    }

    public record NotificationList(long unread, java.util.List<NotificationDto> items) {
    }

    public record StarRequest(boolean starred) {
    }

    public record BulkRequest(java.util.List<Long> ids, Long folderId) {
    }

    /** id is null for the current version. */
    public record VersionDto(Long id, int version, long size, String uploadedAt, boolean current) {
    }

    public record FolderDto(Long id, String name, String createdAt, long fileCount) {
    }

    public record UserDto(Long id, String userName, String email, boolean hasAvatar) {
    }

    public record ShareDto(Long id, UserDto user, String permission, String createdAt) {
    }

    public record ProfileDto(
            Long id,
            String userName,
            String email,
            boolean hasAvatar,
            String createdAt) {
    }

    public record ActivityDto(Long id, String action, String fileName, String details, String createdAt) {
    }

    public record Bucket(String key, String label, long count, long bytes) {
    }

    public record StorageStats(
            long totalFiles,
            long usedBytes,
            long quotaBytes,
            long remainingBytes,
            double usedPercent,
            long trashFiles,
            long trashBytes,
            long versionBytes,
            long sharedByMe,
            long sharedWithMe,
            List<Bucket> breakdown) {
    }

    public record RenameRequest(String name) {
    }

    public record MoveRequest(Long folderId) {
    }

    public record ShareRequest(String email, String permission) {
    }

    public record FolderRequest(String name) {
    }

    public record ProfileUpdateRequest(String userName) {
    }

    public record PasswordRequest(String currentPassword, String newPassword) {
    }
}
