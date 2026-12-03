package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.ShareDto;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileShare;
import com.example.minidrive.entity.Permission;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.FileShareRepository;
import com.example.minidrive.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class FileShareService {

    private final FileShareRepository fileShareRepository;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final ActivityService activityService;
    private final NotificationService notificationService;

    public FileShareService(
            FileShareRepository fileShareRepository,
            UserRepository userRepository,
            FileService fileService,
            ActivityService activityService,
            NotificationService notificationService) {
        this.fileShareRepository = fileShareRepository;
        this.userRepository = userRepository;
        this.fileService = fileService;
        this.activityService = activityService;
        this.notificationService = notificationService;
    }

    public ShareDto share(Long fileId, String actorEmail, String recipientEmail, String permissionName) {
        User actor = fileService.user(actorEmail);
        File file = fileService.accessible(fileId, actor, Permission.RESHARE);

        if (Boolean.TRUE.equals(file.getIsDeleted())) {
            throw ApiException.badRequest("File is in the trash");
        }

        Permission granted = parseGrantable(permissionName);
        Permission actorLevel = fileService.permissionOn(file, actor);
        if (!actorLevel.atLeast(granted)) {
            throw ApiException.forbidden("You cannot grant more access than you have");
        }

        User recipient = userRepository.findByEmail(recipientEmail == null ? "" : recipientEmail.trim())
                .orElseThrow(() -> ApiException.notFound("Recipient not found"));
        if (recipient.getId().equals(file.getUser().getId())) {
            throw ApiException.badRequest("That user already owns this file");
        }
        if (recipient.getId().equals(actor.getId())) {
            throw ApiException.badRequest("You cannot share a file with yourself");
        }

        FileShare share = fileShareRepository
                .findByFileIdAndSharedWithUserId(fileId, recipient.getId())
                .orElseGet(FileShare::new);
        boolean isNew = share.getId() == null;
        boolean changed = !granted.name().equals(share.getPermission());
        share.setFile(file);
        share.setSharedWithUser(recipient);
        share.setSharedBy(actor);
        share.setPermission(granted.name());
        share = fileShareRepository.save(share);

        // sharing again with the same access is not news
        if (changed) {
            String who = FileService.displayName(actor);
            notificationService.notify(recipient, isNew
                    ? who + " shared \"" + file.getFileName() + "\" with you"
                    : who + " changed your access to \"" + file.getFileName() + "\"");
        }

        activityService.log(actor, "SHARE", file.getFileName(),
                "with " + recipient.getEmail() + " (" + granted.name().toLowerCase(Locale.ROOT) + ")");
        return dto(share);
    }

    public List<ShareDto> sharesOf(Long fileId, String actorEmail) {
        User actor = fileService.user(actorEmail);
        fileService.accessible(fileId, actor, Permission.OWNER);
        return fileShareRepository.findByFileId(fileId).stream().map(this::dto).toList();
    }

    /** The owner can remove any share; a recipient can remove their own. */
    public void revoke(Long shareId, String actorEmail) {
        User actor = fileService.user(actorEmail);
        FileShare share = fileShareRepository.findById(shareId)
                .orElseThrow(() -> ApiException.notFound("Share not found"));
        boolean isOwner = share.getFile().getUser().getId().equals(actor.getId());
        boolean isRecipient = share.getSharedWithUser().getId().equals(actor.getId());
        if (!isOwner && !isRecipient) {
            throw ApiException.notFound("Share not found");
        }
        fileShareRepository.delete(share);
        if (isOwner) {
            activityService.log(actor, "UNSHARE", share.getFile().getFileName(),
                    "from " + share.getSharedWithUser().getEmail());
        }
    }

    private Permission parseGrantable(String name) {
        try {
            Permission permission = Permission.valueOf(name.toUpperCase(Locale.ROOT));
            if (permission != Permission.OWNER) {
                return permission;
            }
        } catch (Exception ignored) {
        }
        throw ApiException.badRequest("Permission must be VIEW, DOWNLOAD or RESHARE");
    }

    private ShareDto dto(FileShare share) {
        User u = share.getSharedWithUser();
        return new ShareDto(
                share.getId(),
                new com.example.minidrive.dto.Dtos.UserDto(
                        u.getId(), FileService.displayName(u), u.getEmail(), u.getAvatarPath() != null),
                share.getPermission(),
                share.getCreatedAt().toInstant().toString());
    }
}
