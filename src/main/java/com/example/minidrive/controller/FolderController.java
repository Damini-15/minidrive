package com.example.minidrive.controller;

import com.example.minidrive.dto.Dtos.FolderDto;
import com.example.minidrive.dto.Dtos.FolderRequest;
import com.example.minidrive.service.FolderService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/folders")
public class FolderController {

    private final FolderService folderService;

    public FolderController(FolderService folderService) {
        this.folderService = folderService;
    }

    @GetMapping
    public List<FolderDto> list(Authentication authentication) {
        return folderService.list(authentication.getName());
    }

    @PostMapping
    public FolderDto create(@RequestBody FolderRequest request, Authentication authentication) {
        return folderService.create(authentication.getName(), request.name());
    }

    @PatchMapping("/{id}")
    public FolderDto rename(@PathVariable Long id, @RequestBody FolderRequest request, Authentication authentication) {
        return folderService.rename(id, authentication.getName(), request.name());
    }

    @DeleteMapping("/{id}")
    public Map<String, String> delete(@PathVariable Long id, Authentication authentication) {
        folderService.delete(id, authentication.getName());
        return Map.of("message", "Folder deleted");
    }
}
