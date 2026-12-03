package com.example.minidrive.controller;

import com.example.minidrive.dto.Dtos.VersionDto;
import com.example.minidrive.service.FileKind;
import com.example.minidrive.service.FileService;
import com.example.minidrive.service.FileVersionService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Version history of a file. Only the owner can use these. */
@RestController
@RequestMapping("/api/files/{id}/versions")
public class FileVersionController {

    private final FileVersionService versionService;

    public FileVersionController(FileVersionService versionService) {
        this.versionService = versionService;
    }

    @GetMapping
    public List<VersionDto> list(@PathVariable Long id, Authentication authentication) {
        return versionService.list(id, authentication.getName());
    }

    @PostMapping
    public Map<String, Integer> add(@PathVariable Long id, @RequestParam("file") MultipartFile file,
                                    Authentication authentication) throws IOException {
        return Map.of("version", versionService.addVersion(id, authentication.getName(), file));
    }

    @PostMapping("/{versionId}/restore")
    public Map<String, Integer> restore(@PathVariable Long id, @PathVariable Long versionId,
                                        Authentication authentication) {
        return Map.of("version", versionService.restore(id, versionId, authentication.getName()));
    }

    @GetMapping("/{versionId}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id, @PathVariable Long versionId,
                                           Authentication authentication) {
        FileService.Content content = versionService.download(id, versionId, authentication.getName());
        String name = content.file().getFileName();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(name, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(FileKind.contentType(name)))
                .body(content.data());
    }
}
