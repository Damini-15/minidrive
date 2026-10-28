package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.ActivityDto;
import com.example.minidrive.entity.ActivityLog;
import com.example.minidrive.entity.User;
import com.example.minidrive.repository.ActivityLogRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ActivityService {

    private final ActivityLogRepository activityLogRepository;

    public ActivityService(ActivityLogRepository activityLogRepository) {
        this.activityLogRepository = activityLogRepository;
    }

    public void log(User user, String action, String fileName, String details) {
        ActivityLog entry = new ActivityLog();
        entry.setUser(user);
        entry.setAction(action);
        entry.setFileName(fileName);
        entry.setDetails(details);
        activityLogRepository.save(entry);
    }

    public List<ActivityDto> history(User user) {
        return activityLogRepository.findTop100ByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(a -> new ActivityDto(
                        a.getId(),
                        a.getAction(),
                        a.getFileName(),
                        a.getDetails(),
                        a.getCreatedAt().toInstant().toString()))
                .toList();
    }
}
