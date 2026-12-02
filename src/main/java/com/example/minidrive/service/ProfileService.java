package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.ProfileDto;
import com.example.minidrive.dto.Dtos.UserDto;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
public class ProfileService {

    private static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final S3Service s3Service;
    private final FileService fileService;

    public ProfileService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            S3Service s3Service,
            FileService fileService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.s3Service = s3Service;
        this.fileService = fileService;
    }

    private ProfileDto dto(User user) {
        return new ProfileDto(
                user.getId(),
                FileService.displayName(user),
                user.getEmail(),
                user.getAvatarPath() != null,
                user.getCreatedAt() == null ? null : user.getCreatedAt().toInstant().toString());
    }

    public ProfileDto get(String email) {
        return dto(fileService.user(email));
    }

    public ProfileDto updateName(String email, String userName) {
        User user = fileService.user(email);
        String name = userName == null ? "" : userName.trim();
        if (name.length() < 2 || name.length() > 50) {
            throw ApiException.badRequest("Username must be 2 to 50 characters");
        }
        if (!name.equals(user.getUserName()) && userRepository.existsByUserName(name)) {
            throw ApiException.badRequest("Username already taken");
        }
        user.setUserName(name);
        return dto(userRepository.save(user));
    }

    public void changePassword(String email, String current, String next) {
        User user = fileService.user(email);
        if (current == null || !passwordEncoder.matches(current, user.getPassword())) {
            throw ApiException.badRequest("Current password is incorrect");
        }
        if (next == null || next.length() < 6) {
            throw ApiException.badRequest("New password must be at least 6 characters");
        }
        user.setPassword(passwordEncoder.encode(next));
        userRepository.save(user);
    }

    public ProfileDto setAvatar(String email, MultipartFile file) throws IOException {
        User user = fileService.user(email);
        String name = file.getOriginalFilename();
        String ext = FileKind.extension(name);
        if (!List.of("jpg", "jpeg", "png").contains(ext)) {
            throw ApiException.badRequest("Profile photo must be a JPG or PNG");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw ApiException.badRequest("Profile photo must be 2 MB or smaller");
        }
        byte[] data = file.getBytes();
        if (!FileKind.magicMatches(ext, data)) {
            throw ApiException.badRequest("File content does not match its ." + ext + " extension");
        }

        String oldKey = user.getAvatarPath();
        String key = "users/" + user.getId() + "/avatar-" + UUID.randomUUID() + "." + ext;
        s3Service.uploadBytes(key, data, FileKind.contentType(name));
        user.setAvatarPath(key);
        userRepository.save(user);
        if (oldKey != null) {
            s3Service.deleteFile(oldKey);
        }
        return dto(user);
    }

    public ProfileDto removeAvatar(String email) {
        User user = fileService.user(email);
        String oldKey = user.getAvatarPath();
        if (oldKey != null) {
            user.setAvatarPath(null);
            userRepository.save(user);
            s3Service.deleteFile(oldKey);
        }
        return dto(user);
    }

    /** All site users except the caller, filtered by name or email. */
    public List<UserDto> search(String email, String q) {
        User me = fileService.user(email);
        String needle = q == null ? "" : q.trim();
        return userRepository.search(me.getId(), needle, PageRequest.of(0, 50)).stream()
                .map(u -> new UserDto(u.getId(), FileService.displayName(u), u.getEmail(), u.getAvatarPath() != null))
                .toList();
    }

    public byte[] avatar(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        if (user.getAvatarPath() == null) {
            throw ApiException.notFound("No photo");
        }
        return s3Service.downloadFile(user.getAvatarPath());
    }

    public String avatarType(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("User not found"));
        return user.getAvatarPath() == null ? "image/png" : FileKind.contentType(user.getAvatarPath());
    }
}
