package com.example.minidrive.service;

import com.example.minidrive.dto.Dtos.NotificationDto;
import com.example.minidrive.dto.Dtos.NotificationList;
import com.example.minidrive.entity.Notification;
import com.example.minidrive.entity.User;
import com.example.minidrive.repository.NotificationRepository;
import org.springframework.stereotype.Service;

/** Creates and reads the messages shown under the bell. */
@Service
public class NotificationService {

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public void notify(User recipient, String message) {
        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setMessage(message.length() > 500 ? message.substring(0, 500) : message);
        repository.save(notification);
    }

    /** The latest 20 messages and how many are still unread. */
    public NotificationList latest(User user) {
        return new NotificationList(
                repository.countByRecipientIdAndReadFalse(user.getId()),
                repository.findTop20ByRecipientIdOrderByIdDesc(user.getId()).stream()
                        .map(n -> new NotificationDto(n.getId(), n.getMessage(), n.isRead(),
                                n.getCreatedAt().toInstant().toString()))
                        .toList());
    }

    public void markAllRead(User user) {
        var unread = repository.findByRecipientIdAndReadFalse(user.getId());
        unread.forEach(n -> n.setRead(true));
        repository.saveAll(unread);
    }
}
