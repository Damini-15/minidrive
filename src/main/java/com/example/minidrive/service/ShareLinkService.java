package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.LinkDto;
import com.example.minidrive.dto.Dtos.PublicLinkDto;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.Permission;
import com.example.minidrive.entity.ShareLink;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.ShareLinkRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;

/** Public share links with an expiry date and an optional password. */
@Service
public class ShareLinkService {

    private static final List<Integer> ALLOWED_DAYS = List.of(1, 7, 30);
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(5);

    private final ShareLinkRepository links;
    private final FileService fileService;
    private final S3Service s3Service;
    private final PasswordEncoder passwordEncoder;
    private final ActivityService activityService;
    private final SecureRandom random = new SecureRandom();

    public ShareLinkService(ShareLinkRepository links, FileService fileService, S3Service s3Service,
                            PasswordEncoder passwordEncoder, ActivityService activityService) {
        this.links = links;
        this.fileService = fileService;
        this.s3Service = s3Service;
        this.passwordEncoder = passwordEncoder;
        this.activityService = activityService;
    }

    // ---------- owner actions ----------

    public LinkDto create(Long fileId, String email, Integer days, String password) {
        User user = fileService.user(email);
        File file = fileService.accessible(fileId, user, Permission.OWNER);
        if (Boolean.TRUE.equals(file.getIsDeleted())) {
            throw ApiException.badRequest("File is in the trash");
        }
        if (days == null || !ALLOWED_DAYS.contains(days)) {
            throw ApiException.badRequest("Link can last 1, 7 or 30 days");
        }
        boolean protect = password != null && !password.isEmpty();
        if (protect && (password.length() < 4 || password.length() > 64)) {
            throw ApiException.badRequest("Link password must be 4 to 64 characters");
        }

        byte[] bytes = new byte[24];
        random.nextBytes(bytes);

        ShareLink link = new ShareLink();
        link.setToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
        link.setFile(file);
        link.setPasswordHash(protect ? passwordEncoder.encode(password) : null);
        link.setExpiresAt(Date.from(Instant.now().plus(Duration.ofDays(days))));
        link = links.save(link);

        activityService.log(user, "SHARE", file.getFileName(), "public link for " + days + " day(s)");
        return dto(link);
    }

    public List<LinkDto> list(Long fileId, String email) {
        fileService.accessible(fileId, fileService.user(email), Permission.OWNER);
        Date now = new Date();
        return links.findByFileId(fileId).stream()
                .filter(link -> link.getExpiresAt().after(now))
                .map(this::dto)
                .toList();
    }

    public void disable(Long linkId, String email) {
        User user = fileService.user(email);
        ShareLink link = links.findById(linkId)
                .filter(l -> l.getFile().getUser().getId().equals(user.getId()))
                .orElseThrow(() -> ApiException.notFound("Link not found"));
        links.delete(link);
        activityService.log(user, "UNSHARE", link.getFile().getFileName(), "public link disabled");
    }

    // ---------- public actions (no login) ----------

    public PublicLinkDto info(String token) {
        ShareLink link = usable(token);
        boolean protect = link.getPasswordHash() != null;
        // the file name stays hidden until the password has been given
        return new PublicLinkDto(
                protect,
                protect ? null : link.getFile().getFileName(),
                protect ? null : link.getFile().getFileSize(),
                link.getExpiresAt().toInstant().toString());
    }

    public FileService.Content open(String token, String password) {
        ShareLink link = usable(token);
        if (link.getPasswordHash() != null) {
            checkPassword(link, password);
        }
        link.setOpenCount(link.getOpenCount() + 1);
        links.save(link);
        File file = link.getFile();
        return new FileService.Content(file, s3Service.downloadFile(file.getFilePath()));
    }

    private ShareLink usable(String token) {
        return links.findByToken(token)
                .filter(link -> link.getExpiresAt().after(new Date()))
                .filter(link -> !Boolean.TRUE.equals(link.getFile().getIsDeleted()))
                .orElseThrow(() -> ApiException.notFound("This link is not valid or has expired"));
    }

    private void checkPassword(ShareLink link, String password) {
        if (link.getLockedUntil() != null && link.getLockedUntil().after(new Date())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong passwords. Try again in a few minutes");
        }
        if (password != null && passwordEncoder.matches(password, link.getPasswordHash())) {
            link.setFailedAttempts(0);
            link.setLockedUntil(null);
            return;
        }
        link.setFailedAttempts(link.getFailedAttempts() + 1);
        if (link.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            link.setFailedAttempts(0);
            link.setLockedUntil(Date.from(Instant.now().plus(LOCK_TIME)));
        }
        links.save(link);
        throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong password");
    }

    private LinkDto dto(ShareLink link) {
        return new LinkDto(link.getId(), link.getToken(), link.getPasswordHash() != null,
                link.getExpiresAt().toInstant().toString(), link.getOpenCount());
    }
}
