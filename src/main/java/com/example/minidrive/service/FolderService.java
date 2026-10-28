package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.FolderDto;
import com.example.minidrive.entity.File;
import com.example.minidrive.entity.Folder;
import com.example.minidrive.entity.User;
import com.example.minidrive.exception.ApiException;
import com.example.minidrive.repository.FileRepository;
import com.example.minidrive.repository.FolderRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class FolderService {

    private final FolderRepository folderRepository;
    private final FileRepository fileRepository;
    private final FileService fileService;
    private final ActivityService activityService;

    public FolderService(
            FolderRepository folderRepository,
            FileRepository fileRepository,
            FileService fileService,
            ActivityService activityService) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
        this.fileService = fileService;
        this.activityService = activityService;
    }

    private FolderDto dto(Folder folder) {
        long count = fileRepository.findByFolderId(folder.getId()).stream()
                .filter(f -> !Boolean.TRUE.equals(f.getIsDeleted()))
                .count();
        return new FolderDto(folder.getId(), folder.getName(),
                folder.getCreatedAt().toInstant().toString(), count);
    }

    private String validName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 100 || clean.contains("/") || clean.contains("\\")) {
            throw ApiException.badRequest("Enter a valid folder name (up to 100 characters)");
        }
        return clean;
    }

    private Folder owned(Long id, User user) {
        Folder folder = folderRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Folder not found"));
        if (!folder.getUser().getId().equals(user.getId())) {
            throw ApiException.notFound("Folder not found");
        }
        return folder;
    }

    public List<FolderDto> list(String email) {
        User user = fileService.user(email);
        return folderRepository.findByUserId(user.getId()).stream()
                .sorted(Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)))
                .map(this::dto)
                .toList();
    }

    public FolderDto create(String email, String name) {
        User user = fileService.user(email);
        String clean = validName(name);
        boolean exists = folderRepository.findByUserId(user.getId()).stream()
                .anyMatch(f -> f.getName().equalsIgnoreCase(clean));
        if (exists) {
            throw ApiException.badRequest("A folder with that name already exists");
        }
        Folder folder = new Folder();
        folder.setUser(user);
        folder.setName(clean);
        folder = folderRepository.save(folder);
        activityService.log(user, "CREATE_FOLDER", clean, null);
        return dto(folder);
    }

    public FolderDto rename(Long id, String email, String name) {
        User user = fileService.user(email);
        Folder folder = owned(id, user);
        folder.setName(validName(name));
        return dto(folderRepository.save(folder));
    }

    /** Deleting a folder keeps its files: they move back to My Files. */
    public void delete(Long id, String email) {
        User user = fileService.user(email);
        Folder folder = owned(id, user);
        for (File file : fileRepository.findByFolderId(folder.getId())) {
            file.setFolder(null);
            fileRepository.save(file);
        }
        folderRepository.delete(folder);
    }
}
