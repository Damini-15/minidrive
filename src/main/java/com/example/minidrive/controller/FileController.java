package com.example.minidrive.controller;

import com.example.minidrive.dto.Dtos.FileDto;
import com.example.minidrive.dto.Dtos.MoveRequest;
import com.example.minidrive.dto.Dtos.RenameRequest;
import com.example.minidrive.dto.Dtos.ShareDto;
import com.example.minidrive.dto.Dtos.ShareRequest;
import com.example.minidrive.service.FileKind;
import com.example.minidrive.service.FileService;
import com.example.minidrive.service.FileShareService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileService fileService;
    private final FileShareService fileShareService;

    public FileController(FileService fileService, FileShareService fileShareService) {
        this.fileService = fileService;
        this.fileShareService = fileShareService;
    }

    @PostMapping("/upload")
    public FileDto upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "folderId", required = false) Long folderId,
            @RequestParam(value = "allowDuplicate", defaultValue = "false") boolean allowDuplicate,
            Authentication authentication) throws IOException {
        return fileService.upload(file, authentication.getName(), folderId, allowDuplicate);
    }

    @GetMapping
    public List<FileDto> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String dir,
            @RequestParam(required = false) Long folderId,
            @RequestParam(defaultValue = "false") boolean all,
            Authentication authentication) {
        return fileService.list(authentication.getName(), q, kind, sort, dir, folderId, all);
    }

    @GetMapping("/recent")
    public List<FileDto> recent(
            @RequestParam(defaultValue = "12") int limit,
            Authentication authentication) {
        return fileService.recent(authentication.getName(), Math.min(Math.max(limit, 1), 50));
    }

    @GetMapping("/trash")
    public List<FileDto> trash(Authentication authentication) {
        return fileService.trash(authentication.getName());
    }

    @GetMapping("/starred")
    public List<FileDto> starred(Authentication authentication) {
        return fileService.starred(authentication.getName());
    }

    @PatchMapping("/{id}/star")
    public ResponseEntity<Void> star(@PathVariable Long id,
                                     @RequestBody com.example.minidrive.dto.Dtos.StarRequest request,
                                     Authentication authentication) {
        fileService.setStarred(id, authentication.getName(), request.starred());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bulk/trash")
    public Map<String, Integer> bulkTrash(@RequestBody com.example.minidrive.dto.Dtos.BulkRequest request,
                                          Authentication authentication) {
        return Map.of("count", fileService.trashMany(request.ids(), authentication.getName()));
    }

    @PostMapping("/bulk/move")
    public Map<String, Integer> bulkMove(@RequestBody com.example.minidrive.dto.Dtos.BulkRequest request,
                                         Authentication authentication) {
        return Map.of("count", fileService.moveMany(request.ids(), authentication.getName(), request.folderId()));
    }

    @PostMapping("/bulk/download")
    public void bulkDownload(@RequestBody com.example.minidrive.dto.Dtos.BulkRequest request,
                             Authentication authentication,
                             jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        // all permissions are checked before the first byte is sent
        var files = fileService.selection(request.ids(), authentication.getName(),
                com.example.minidrive.entity.Permission.DOWNLOAD);
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename("cloudvault-files.zip").build().toString());
        fileService.writeZip(files, authentication.getName(), response.getOutputStream());
    }

    @GetMapping("/shared-by-me")
    public List<com.example.minidrive.dto.Dtos.SharedByMeDto> sharedByMe(Authentication authentication) {
        return fileService.sharedByMe(authentication.getName());
    }

    @GetMapping("/shared")
    public List<FileDto> shared(Authentication authentication) {
        return fileService.sharedWithMe(authentication.getName());
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id, Authentication authentication) {
        FileService.Content content = fileService.download(id, authentication.getName());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.file().getFileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(FileKind.contentType(content.file().getFileName())))
                .body(content.data());
    }

    @GetMapping("/{id}/preview")
    public ResponseEntity<byte[]> preview(@PathVariable Long id, Authentication authentication) {
        FileService.Content content = fileService.preview(id, authentication.getName());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(content.file().getFileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(FileKind.contentType(content.file().getFileName())))
                .body(content.data());
    }

    @GetMapping("/{id}/thumbnail")
    public ResponseEntity<byte[]> thumbnail(@PathVariable Long id, Authentication authentication) {
        byte[] png = fileService.thumbnail(id, authentication.getName());
        if (png == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(30)).cachePrivate())
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    @PatchMapping("/{id}/rename")
    public FileDto rename(@PathVariable Long id, @RequestBody RenameRequest request, Authentication authentication) {
        return fileService.rename(id, authentication.getName(), request.name());
    }

    @PatchMapping("/{id}/move")
    public ResponseEntity<Void> move(@PathVariable Long id, @RequestBody MoveRequest request, Authentication authentication) {
        fileService.move(id, authentication.getName(), request.folderId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public Map<String, String> delete(@PathVariable Long id, Authentication authentication) {
        fileService.softDelete(id, authentication.getName());
        return Map.of("message", "File moved to trash");
    }

    @PostMapping("/{id}/restore")
    public Map<String, String> restore(@PathVariable Long id, Authentication authentication) {
        fileService.restore(id, authentication.getName());
        return Map.of("message", "File restored");
    }

    @DeleteMapping("/{id}/permanent")
    public Map<String, String> deleteForever(@PathVariable Long id, Authentication authentication) {
        fileService.deleteForever(id, authentication.getName());
        return Map.of("message", "File deleted permanently");
    }

    @PostMapping("/{id}/share")
    public ShareDto share(@PathVariable Long id, @RequestBody ShareRequest request, Authentication authentication) {
        return fileShareService.share(id, authentication.getName(), request.email(), request.permission());
    }

    @GetMapping("/{id}/shares")
    public List<ShareDto> shares(@PathVariable Long id, Authentication authentication) {
        return fileShareService.sharesOf(id, authentication.getName());
    }

    @DeleteMapping("/shares/{shareId}")
    public Map<String, String> revoke(@PathVariable Long shareId, Authentication authentication) {
        fileShareService.revoke(shareId, authentication.getName());
        return Map.of("message", "Access removed");
    }
}
