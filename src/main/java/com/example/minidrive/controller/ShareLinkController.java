package com.example.minidrive.controller;

import com.example.minidrive.dto.Dtos.LinkDto;
import com.example.minidrive.dto.Dtos.LinkPasswordRequest;
import com.example.minidrive.dto.Dtos.LinkRequest;
import com.example.minidrive.dto.Dtos.PublicLinkDto;
import com.example.minidrive.service.FileKind;
import com.example.minidrive.service.FileService;
import com.example.minidrive.service.ShareLinkService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Share links. Only the /api/public/** routes work without signing in. */
@RestController
@RequestMapping("/api")
public class ShareLinkController {

    private final ShareLinkService shareLinkService;

    public ShareLinkController(ShareLinkService shareLinkService) {
        this.shareLinkService = shareLinkService;
    }

    @PostMapping("/files/{id}/links")
    public LinkDto create(@PathVariable Long id, @RequestBody LinkRequest request, Authentication authentication) {
        return shareLinkService.create(id, authentication.getName(), request.days(), request.password());
    }

    @GetMapping("/files/{id}/links")
    public List<LinkDto> list(@PathVariable Long id, Authentication authentication) {
        return shareLinkService.list(id, authentication.getName());
    }

    @DeleteMapping("/links/{linkId}")
    public Map<String, String> disable(@PathVariable Long linkId, Authentication authentication) {
        shareLinkService.disable(linkId, authentication.getName());
        return Map.of("message", "Link disabled");
    }

    @GetMapping("/public/links/{token}")
    public PublicLinkDto info(@PathVariable String token) {
        return shareLinkService.info(token);
    }

    // POST so that the password travels in the request body, never in the address
    @PostMapping("/public/links/{token}/open")
    public ResponseEntity<byte[]> open(@PathVariable String token, @RequestBody LinkPasswordRequest request) {
        FileService.Content content = shareLinkService.open(token, request.password());
        String name = content.file().getFileName();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(FileKind.contentType(name)))
                .body(content.data());
    }
}
