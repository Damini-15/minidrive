package com.example.minidrive.controller;

import com.example.minidrive.dto.Dtos.ActivityDto;
import com.example.minidrive.dto.Dtos.PasswordRequest;
import com.example.minidrive.dto.Dtos.ProfileDto;
import com.example.minidrive.dto.Dtos.ProfileUpdateRequest;
import com.example.minidrive.dto.Dtos.StorageStats;
import com.example.minidrive.dto.Dtos.UserDto;
import com.example.minidrive.service.ActivityService;
import com.example.minidrive.service.FileService;
import com.example.minidrive.service.ProfileService;
import com.example.minidrive.service.StorageService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Storage stats, profile, user search and activity history. */
@RestController
@RequestMapping("/api")
public class AccountController {

    private final StorageService storageService;
    private final ProfileService profileService;
    private final ActivityService activityService;
    private final FileService fileService;
    private final com.example.minidrive.service.NotificationService notificationService;

    public AccountController(
            StorageService storageService,
            ProfileService profileService,
            ActivityService activityService,
            FileService fileService,
            com.example.minidrive.service.NotificationService notificationService) {
        this.storageService = storageService;
        this.profileService = profileService;
        this.activityService = activityService;
        this.fileService = fileService;
        this.notificationService = notificationService;
    }

    @GetMapping("/storage")
    public StorageStats storage(Authentication authentication) {
        return storageService.stats(authentication.getName());
    }

    @GetMapping("/profile")
    public ProfileDto profile(Authentication authentication) {
        return profileService.get(authentication.getName());
    }

    @PutMapping("/profile")
    public ProfileDto updateProfile(@RequestBody ProfileUpdateRequest request, Authentication authentication) {
        return profileService.updateName(authentication.getName(), request.userName());
    }

    @PutMapping("/profile/password")
    public Map<String, String> changePassword(@RequestBody PasswordRequest request, Authentication authentication) {
        profileService.changePassword(authentication.getName(), request.currentPassword(), request.newPassword());
        return Map.of("message", "Password updated");
    }

    @PostMapping("/profile/avatar")
    public ProfileDto avatar(@RequestParam("file") MultipartFile file, Authentication authentication) throws IOException {
        return profileService.setAvatar(authentication.getName(), file);
    }

    @DeleteMapping("/profile/avatar")
    public ProfileDto removeAvatar(Authentication authentication) {
        return profileService.removeAvatar(authentication.getName());
    }

    @GetMapping("/users/search")
    public List<UserDto> searchUsers(@RequestParam(defaultValue = "") String q, Authentication authentication) {
        return profileService.search(authentication.getName(), q);
    }

    @GetMapping("/users/{id}/avatar")
    public ResponseEntity<byte[]> userAvatar(@PathVariable Long id) {
        byte[] data = profileService.avatar(id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .contentType(MediaType.parseMediaType(profileService.avatarType(id)))
                .body(data);
    }

    @GetMapping("/notifications")
    public com.example.minidrive.dto.Dtos.NotificationList notifications(Authentication authentication) {
        return notificationService.latest(fileService.user(authentication.getName()));
    }

    @PostMapping("/notifications/read")
    public Map<String, String> readNotifications(Authentication authentication) {
        notificationService.markAllRead(fileService.user(authentication.getName()));
        return Map.of("message", "Marked as read");
    }

    @GetMapping("/activity")
    public List<ActivityDto> activity(Authentication authentication) {
        return activityService.history(fileService.user(authentication.getName()));
    }
}
