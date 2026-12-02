package com.example.minidrive.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Empties expired files from every user's trash: shortly after startup, then every night at 03:00. */
@Component
public class TrashPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(TrashPurgeJob.class);

    private final FileService fileService;

    public TrashPurgeJob(FileService fileService) {
        this.fileService = fileService;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = Long.MAX_VALUE)
    public void onStartup() {
        run();
    }

    @Scheduled(cron = "0 0 3 * * *")
    public void nightly() {
        run();
    }

    private void run() {
        int removed = fileService.purgeExpiredTrash();
        if (removed > 0) {
            log.info("Trash purge removed {} expired file(s)", removed);
        }
    }
}
