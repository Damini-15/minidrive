package com.example.minidrive.service;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** File-type rules: what may be uploaded and how files are grouped. */
public final class FileKind {

    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "jpg", "jpeg", "png");

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png");

    private FileKind() {
    }

    public static String extension(String fileName) {
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** images, pdf, word or other */
    public static String of(String fileName) {
        return switch (extension(fileName)) {
            case "jpg", "jpeg", "png" -> "images";
            case "pdf" -> "pdf";
            case "docx" -> "word";
            default -> "other";
        };
    }

    public static String contentType(String fileName) {
        return CONTENT_TYPES.getOrDefault(extension(fileName), "application/octet-stream");
    }

    /** Checks the first bytes of the upload against the claimed extension. */
    public static boolean magicMatches(String ext, byte[] head) {
        if (head.length < 4) {
            return false;
        }
        return switch (ext) {
            case "pdf" -> head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F';
            case "png" -> (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G';
            case "jpg", "jpeg" -> (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF;
            case "docx" -> head[0] == 'P' && head[1] == 'K';
            default -> false;
        };
    }
}
