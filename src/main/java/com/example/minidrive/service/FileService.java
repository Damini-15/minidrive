package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.FileDto;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileShare;
import com.example.minidrive.entity.Folder;
import com.example.minidrive.entity.Permission;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.FileRepository;
import com.example.minidrive.repository.FileShareRepository;
import com.example.minidrive.repository.FolderRepository;
import com.example.minidrive.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FileService {

    private final S3Service s3Service;
    private final FileRepository fileRepository;
    private final UserRepository userRepository;
    private final FileShareRepository fileShareRepository;
    private final FolderRepository folderRepository;
    private final ActivityService activityService;
    private final ThumbnailService thumbnailService;
    private final StorageService storageService;
    private final FileTextService fileTextService;
    private final com.example.minidrive.repository.ShareLinkRepository shareLinkRepository;
    private final com.example.minidrive.repository.FileVersionRepository versionRepository;

    @Value("${app.trash.retention-days:30}")
    private int trashRetentionDays;

    @Value("${app.upload.max-bytes}")
    private long maxUploadBytes;

    public FileService(
            S3Service s3Service,
            FileRepository fileRepository,
            UserRepository userRepository,
            FileShareRepository fileShareRepository,
            FolderRepository folderRepository,
            ActivityService activityService,
            ThumbnailService thumbnailService,
            StorageService storageService,
            FileTextService fileTextService,
            com.example.minidrive.repository.ShareLinkRepository shareLinkRepository,
            com.example.minidrive.repository.FileVersionRepository versionRepository) {
        this.s3Service = s3Service;
        this.fileRepository = fileRepository;
        this.userRepository = userRepository;
        this.fileShareRepository = fileShareRepository;
        this.folderRepository = folderRepository;
        this.activityService = activityService;
        this.thumbnailService = thumbnailService;
        this.storageService = storageService;
        this.fileTextService = fileTextService;
        this.shareLinkRepository = shareLinkRepository;
        this.versionRepository = versionRepository;
    }

    // ---------- helpers ----------

    public User user(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    /** The user's access to a file, or null when they have none. */
    public Permission permissionOn(File file, User user) {
        if (file.getUser().getId().equals(user.getId())) {
            return Permission.OWNER;
        }
        if (Boolean.TRUE.equals(file.getIsDeleted())) {
            return null;
        }
        return fileShareRepository
                .findByFileIdAndSharedWithUserId(file.getId(), user.getId())
                .map(share -> parse(share.getPermission()))
                .orElse(null);
    }

    private Permission parse(String value) {
        try {
            return Permission.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return Permission.VIEW;
        }
    }

    /** Loads a file the user may access at the given level; owners may also reach files in Trash. */
    public File accessible(Long fileId, User user, Permission minimum) {
        File file = fileRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("File not found"));
        Permission permission = permissionOn(file, user);
        if (permission == null) {
            throw ApiException.notFound("File not found");
        }
        if (!permission.atLeast(minimum)) {
            throw ApiException.forbidden("You do not have permission to do this");
        }
        return file;
    }

    private File owned(Long fileId, User user) {
        return accessible(fileId, user, Permission.OWNER);
    }

    private static boolean deleted(File file) {
        return Boolean.TRUE.equals(file.getIsDeleted());
    }

    private Map<Long, Long> sharedCounts(User owner) {
        return fileShareRepository.findByFileUserId(owner.getId()).stream()
                .collect(Collectors.groupingBy(s -> s.getFile().getId(), Collectors.counting()));
    }

    private FileDto dto(File file, Permission permission, long sharedCount, Long shareId) {
        User owner = file.getUser();
        return new FileDto(
                file.getId(),
                file.getFileName(),
                FileKind.extension(file.getFileName()).toUpperCase(Locale.ROOT),
                FileKind.of(file.getFileName()),
                file.getFileSize(),
                file.getCreatedAt() == null ? null : file.getCreatedAt().toInstant().toString(),
                file.getDeletedAt() == null ? null : file.getDeletedAt().toInstant().toString(),
                file.getDeletedAt() == null ? null
                        : file.getDeletedAt().toInstant().plus(java.time.Duration.ofDays(trashRetentionDays)).toString(),
                file.getFolder() == null ? null : file.getFolder().getId(),
                displayName(owner),
                owner.getEmail(),
                permission.name(),
                sharedCount,
                shareId,
                permission == Permission.OWNER && file.isStarred(),
                file.getVersion(),
                null);
    }

    public static String displayName(User user) {
        if (user.getUserName() != null && !user.getUserName().isBlank()) {
            return user.getUserName();
        }
        return user.getEmail().split("@")[0];
    }

    // ---------- upload ----------

    public FileDto upload(MultipartFile multipart, String email, Long folderId) throws IOException {
        return upload(multipart, email, folderId, false);
    }

    public FileDto upload(MultipartFile multipart, String email, Long folderId, boolean allowDuplicate) throws IOException {
        User user = user(email);

        validateUpload(multipart, multipart == null ? "" : multipart.getOriginalFilename());
        String name = cleanName(multipart.getOriginalFilename());

        if (storageService.usedBytes(user) + multipart.getSize() > storageService.quotaBytes()) {
            throw new ApiException(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE,
                    "Storage quota exceeded. Free up space by emptying the trash");
        }

        byte[] bytes = multipart.getBytes();
        String hash = sha256(bytes);
        if (!allowDuplicate) {
            var existing = fileRepository.findFirstByUserIdAndContentHashAndIsDeletedFalse(user.getId(), hash);
            if (existing.isPresent()) {
                throw new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                        "'" + name + "' has the same content as '" + existing.get().getFileName() + "', which you already uploaded");
            }
        }

        Folder folder = folderId == null ? null : ownedFolder(folderId, user);

        File file = new File();
        file.setContentHash(hash);
        file.setUser(user);
        file.setFolder(folder);
        file.setFileName(name);
        file.setFilePath(s3Service.uploadFile(multipart, user.getId(), name));
        file.setFileSize(multipart.getSize());
        file.setFileType(FileKind.contentType(name));
        file.setIsDeleted(false);
        file = fileRepository.save(file);
        fileTextService.index(file.getId(), name, bytes);

        activityService.log(user, "UPLOAD", name, null);
        return dto(file, Permission.OWNER, 0, null);
    }

    /** Rejects empty, unsupported, oversized or mislabelled files. */
    void validateUpload(MultipartFile multipart, String original) throws IOException {
        if (multipart == null || multipart.isEmpty()) {
            throw ApiException.badRequest("Choose a file to upload");
        }

        String ext = FileKind.extension(cleanName(original));

        if (!FileKind.ALLOWED_EXTENSIONS.contains(ext)) {
            throw ApiException.badRequest("Unsupported file type. Allowed: PDF, DOCX, JPG, JPEG, PNG");
        }
        if (multipart.getSize() > maxUploadBytes) {
            throw new ApiException(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE,
                    "File is too large. Maximum size is " + (maxUploadBytes / (1024 * 1024)) + " MB");
        }

        byte[] head = new byte[8];
        try (var in = multipart.getInputStream()) {
            int read = in.read(head);
            if (read < 4 || !FileKind.magicMatches(ext, head)) {
                throw ApiException.badRequest("File content does not match its ." + ext + " extension");
            }
        }
    }

    static String sha256(byte[] data) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String cleanName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            throw ApiException.badRequest("File has no name");
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private Folder ownedFolder(Long folderId, User user) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> ApiException.notFound("Folder not found"));
        if (!folder.getUser().getId().equals(user.getId())) {
            throw ApiException.notFound("Folder not found");
        }
        return folder;
    }

    // ---------- listing ----------

    /**
     * My Files. Without a search term or "all" it shows one folder level
     * (the root when folderId is null).
     */
    public List<FileDto> list(String email, String q, String kind, String sort, String dir,
                              Long folderId, boolean all) {
        User user = user(email);
        Map<Long, Long> counts = sharedCounts(user);
        boolean searching = q != null && !q.isBlank();
        String needle = searching ? q.trim().toLowerCase(Locale.ROOT) : "";

        if (searching) {
            return search(user, needle, kind, comparator(sort, dir), counts);
        }

        List<File> files = fileRepository.findByUserIdAndIsDeletedFalse(user.getId()).stream()
                .filter(f -> all
                        || (folderId == null ? f.getFolder() == null
                        : f.getFolder() != null && f.getFolder().getId().equals(folderId)))
                .filter(f -> kind == null || kind.isBlank() || kind.equals(FileKind.of(f.getFileName())))
                .sorted(comparator(sort, dir))
                .toList();

        return files.stream()
                .map(f -> dto(f, Permission.OWNER, counts.getOrDefault(f.getId(), 0L), null))
                .toList();
    }

    /** Matches file names and the text inside files, across my own files and files shared with me. */
    private List<FileDto> search(User user, String needle, String kind, Comparator<File> order,
                                 Map<Long, Long> counts) {
        Map<Long, FileShare> incoming = fileShareRepository.findBySharedWithUserId(user.getId()).stream()
                .filter(s -> !deleted(s.getFile()))
                .collect(Collectors.toMap(s -> s.getFile().getId(), Function.identity(), (x, y) -> x));

        List<File> candidates = java.util.stream.Stream.concat(
                        fileRepository.findByUserIdAndIsDeletedFalse(user.getId()).stream(),
                        incoming.values().stream().map(FileShare::getFile))
                .filter(f -> kind == null || kind.isBlank() || kind.equals(FileKind.of(f.getFileName())))
                .toList();

        Map<Long, String> inText = fileTextService.search(candidates.stream().map(File::getId).toList(), needle);

        return candidates.stream()
                .filter(f -> f.getFileName().toLowerCase(Locale.ROOT).contains(needle) || inText.containsKey(f.getId()))
                .sorted(order)
                .map(f -> {
                    FileShare share = incoming.get(f.getId());
                    FileDto found = share == null
                            ? dto(f, Permission.OWNER, counts.getOrDefault(f.getId(), 0L), null)
                            : dto(f, parse(share.getPermission()), 0, share.getId());
                    return found.withSnippet(inText.get(f.getId()));
                })
                .toList();
    }

    private Comparator<File> comparator(String sort, String dir) {
        Comparator<File> comparator = switch (sort == null ? "date" : sort) {
            case "name" -> Comparator.comparing(f -> f.getFileName().toLowerCase(Locale.ROOT));
            case "size" -> Comparator.comparing(f -> f.getFileSize() == null ? 0L : f.getFileSize());
            default -> Comparator.comparing(File::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder()));
        };
        boolean descending = dir == null ? !"name".equals(sort) : "desc".equalsIgnoreCase(dir);
        return descending ? comparator.reversed() : comparator;
    }

    public List<FileDto> recent(String email, int limit) {
        User user = user(email);
        Map<Long, Long> counts = sharedCounts(user);
        return fileRepository.findByUserIdAndIsDeletedFalse(user.getId()).stream()
                .sorted(Comparator.comparing(File::getCreatedAt).reversed())
                .limit(limit)
                .map(f -> dto(f, Permission.OWNER, counts.getOrDefault(f.getId(), 0L), null))
                .toList();
    }

    public List<FileDto> trash(String email) {
        User user = user(email);
        return fileRepository.findByUserIdAndIsDeletedTrue(user.getId()).stream()
                .sorted(Comparator.comparing(
                        (File f) -> f.getDeletedAt() == null ? new Date(0) : f.getDeletedAt()).reversed())
                .map(f -> dto(f, Permission.OWNER, 0, null))
                .toList();
    }

    public List<FileDto> sharedWithMe(String email) {
        User user = user(email);
        return fileShareRepository.findBySharedWithUserId(user.getId()).stream()
                .filter(s -> !deleted(s.getFile()))
                .sorted(Comparator.comparing(FileShare::getCreatedAt).reversed())
                .map(s -> dto(s.getFile(), parse(s.getPermission()), 0, s.getId()))
                .toList();
    }

    /** Files this user shared with others (as owner, or by re-sharing), newest first. */
    public List<com.example.minidrive.dto.Dtos.SharedByMeDto> sharedByMe(String email) {
        User user = user(email);
        return fileShareRepository.findGivenBy(user.getId()).stream()
                .filter(s -> !deleted(s.getFile()))
                .sorted(Comparator.comparing(FileShare::getCreatedAt).reversed())
                .map(s -> {
                    User to = s.getSharedWithUser();
                    return new com.example.minidrive.dto.Dtos.SharedByMeDto(
                            s.getId(),
                            dto(s.getFile(), permissionOn(s.getFile(), user), 0, s.getId()),
                            new com.example.minidrive.dto.Dtos.UserDto(
                                    to.getId(), displayName(to), to.getEmail(), to.getAvatarPath() != null),
                            s.getPermission(),
                            s.getCreatedAt().toInstant().toString());
                })
                .toList();
    }

    // ---------- content ----------

    public record Content(File file, byte[] data) {
    }

    public Content download(Long id, String email) {
        User user = user(email);
        File file = accessible(id, user, Permission.DOWNLOAD);
        if (deleted(file)) {
            throw ApiException.badRequest("File is in the trash");
        }
        byte[] data = s3Service.downloadFile(file.getFilePath());
        activityService.log(user, "DOWNLOAD", file.getFileName(), null);
        return new Content(file, data);
    }

    public Content preview(Long id, String email) {
        User user = user(email);
        File file = accessible(id, user, Permission.VIEW);
        return new Content(file, s3Service.downloadFile(file.getFilePath()));
    }

    /** PNG thumbnail bytes, or null when the type has no preview. */
    public byte[] thumbnail(Long id, String email) {
        User user = user(email);
        File file = accessible(id, user, Permission.VIEW);
        String ext = FileKind.extension(file.getFileName());
        if (ext.equals("docx")) {
            return null;
        }
        return thumbnailService.render(s3Service.downloadFile(file.getFilePath()), ext);
    }

    // ---------- changes ----------

    public FileDto rename(Long id, String email, String newName) {
        User user = user(email);
        File file = owned(id, user);
        String oldName = file.getFileName();
        String ext = FileKind.extension(oldName);

        String name = newName == null ? "" : newName.trim();
        if (name.isEmpty() || name.contains("/") || name.contains("\\")) {
            throw ApiException.badRequest("Enter a valid file name");
        }
        if (!FileKind.extension(name).equals(ext)) {
            name = name + "." + ext;
        }
        if (name.length() > 200) {
            throw ApiException.badRequest("File name is too long");
        }

        file.setFileName(name);
        fileRepository.save(file);
        activityService.log(user, "RENAME", name, "from " + oldName);
        return dto(file, Permission.OWNER, 0, null);
    }

    public void move(Long id, String email, Long folderId) {
        User user = user(email);
        File file = owned(id, user);
        file.setFolder(folderId == null ? null : ownedFolder(folderId, user));
        fileRepository.save(file);
    }

    public void setStarred(Long id, String email, boolean starred) {
        File file = owned(id, user(email));
        file.setStarred(starred);
        fileRepository.save(file);
    }

    public List<FileDto> starred(String email) {
        User user = user(email);
        Map<Long, Long> counts = sharedCounts(user);
        return fileRepository.findByUserIdAndIsDeletedFalse(user.getId()).stream()
                .filter(File::isStarred)
                .sorted(Comparator.comparing(File::getCreatedAt).reversed())
                .map(f -> dto(f, Permission.OWNER, counts.getOrDefault(f.getId(), 0L), null))
                .toList();
    }

    // ---------- bulk actions ----------

    private static final int MAX_BULK = 50;

    /**
     * Loads every selected file and checks the user's permission on all of them first, so a bulk
     * action either applies to the whole selection or to none of it.
     */
    public List<File> selection(List<Long> ids, String email, Permission needed) {
        if (ids == null || ids.isEmpty()) {
            throw ApiException.badRequest("Select at least one file");
        }
        if (ids.size() > MAX_BULK) {
            throw ApiException.badRequest("Select at most " + MAX_BULK + " files at a time");
        }
        User user = user(email);
        return ids.stream().distinct().map(id -> {
            File file = accessible(id, user, needed);
            if (deleted(file)) {
                throw ApiException.badRequest("'" + file.getFileName() + "' is in the trash");
            }
            return file;
        }).toList();
    }

    public int trashMany(List<Long> ids, String email) {
        List<File> files = selection(ids, email, Permission.OWNER);
        files.forEach(f -> softDelete(f.getId(), email));
        return files.size();
    }

    public int moveMany(List<Long> ids, String email, Long folderId) {
        List<File> files = selection(ids, email, Permission.OWNER);
        Folder folder = folderId == null ? null : ownedFolder(folderId, user(email));
        files.forEach(f -> f.setFolder(folder));
        fileRepository.saveAll(files);
        return files.size();
    }

    /** Writes the files into a ZIP, holding only one file in memory at a time. */
    public void writeZip(List<File> files, String email, java.io.OutputStream out) throws IOException {
        User user = user(email);
        java.util.Set<String> used = new java.util.HashSet<>();
        try (var zip = new java.util.zip.ZipOutputStream(out)) {
            for (File file : files) {
                String name = file.getFileName();
                int dot = name.lastIndexOf('.');
                for (int n = 2; !used.add(name.toLowerCase(Locale.ROOT)); n++) {
                    String original = file.getFileName();
                    name = dot < 0 ? original + " (" + n + ")"
                            : original.substring(0, dot) + " (" + n + ")" + original.substring(dot);
                }
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                zip.write(s3Service.downloadFile(file.getFilePath()));
                zip.closeEntry();
                activityService.log(user, "DOWNLOAD", file.getFileName(), "in a ZIP");
            }
        }
    }

    private void deleteVersions(File file) {
        versionRepository.findByFileIdOrderByVersionNoDesc(file.getId()).forEach(v -> {
            s3Service.deleteFile(v.getFilePath());
            versionRepository.delete(v);
        });
    }

    public void softDelete(Long id, String email) {
        User user = user(email);
        File file = owned(id, user);
        if (deleted(file)) {
            throw ApiException.badRequest("File already deleted");
        }
        file.setIsDeleted(true);
        file.setDeletedAt(new Date());
        fileRepository.save(file);
        activityService.log(user, "DELETE", file.getFileName(), "moved to trash");
    }

    public void restore(Long id, String email) {
        User user = user(email);
        File file = owned(id, user);
        if (!deleted(file)) {
            throw ApiException.badRequest("File is not in the trash");
        }
        file.setIsDeleted(false);
        file.setDeletedAt(null);
        fileRepository.save(file);
        activityService.log(user, "RESTORE", file.getFileName(), null);
    }

    public void deleteForever(Long id, String email) {
        User user = user(email);
        File file = owned(id, user);
        if (!deleted(file)) {
            throw ApiException.badRequest("Move the file to the trash first");
        }
        fileShareRepository.deleteAll(fileShareRepository.findByFileId(file.getId()));
        shareLinkRepository.deleteAll(shareLinkRepository.findByFileId(file.getId()));
        deleteVersions(file);
        fileTextService.remove(file.getId());
        s3Service.deleteFile(file.getFilePath());
        fileRepository.delete(file);
        activityService.log(user, "DELETE", file.getFileName(), "deleted permanently");
    }

    /**
     * Permanently removes every file that has been in the trash longer than the retention period.
     * One failing file (for example an S3 error) never stops the rest from being purged.
     *
     * @return how many files were removed
     */
    public int purgeExpiredTrash() {
        Date cutoff = Date.from(java.time.Instant.now().minus(java.time.Duration.ofDays(trashRetentionDays)));
        int removed = 0;
        for (File file : fileRepository.findByIsDeletedTrueAndDeletedAtBefore(cutoff)) {
            try {
                fileShareRepository.deleteAll(fileShareRepository.findByFileId(file.getId()));
                shareLinkRepository.deleteAll(shareLinkRepository.findByFileId(file.getId()));
                deleteVersions(file);
                fileTextService.remove(file.getId());
                s3Service.deleteFile(file.getFilePath());
                fileRepository.delete(file);
                activityService.log(file.getUser(), "DELETE", file.getFileName(),
                        "auto-deleted after " + trashRetentionDays + " days in trash");
                removed++;
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(FileService.class)
                        .warn("Could not purge trashed file {}: {}", file.getId(), e.getMessage());
            }
        }
        return removed;
    }
}
