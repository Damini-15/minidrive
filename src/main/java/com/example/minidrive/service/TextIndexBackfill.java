package com.example.minidrive.service;

import com.example.minidrive.entity.File;
import com.example.minidrive.repository.FileTextRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once after startup, reads the text of files uploaded before content search existed, one at a time. */
@Component
public class TextIndexBackfill {

    private static final Logger log = LoggerFactory.getLogger(TextIndexBackfill.class);

    private final FileTextRepository repository;
    private final FileTextService fileTextService;
    private final S3Service s3Service;

    public TextIndexBackfill(FileTextRepository repository, FileTextService fileTextService, S3Service s3Service) {
        this.repository = repository;
        this.fileTextService = fileTextService;
        this.s3Service = s3Service;
    }

    @Scheduled(initialDelay = 20_000, fixedDelay = Long.MAX_VALUE)
    public void run() {
        for (File file : repository.findUnindexed()) {
            try {
                fileTextService.index(file.getId(), file.getFileName(), s3Service.downloadFile(file.getFilePath()));
            } catch (RuntimeException e) {
                log.warn("Could not index file {}: {}", file.getId(), e.getMessage());
            }
        }
    }
}
