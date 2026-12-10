package com.revisia.notif;

import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.revisia.common.ApiException;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public record NotificationDto(Long id, Long quizId, String message, boolean read, OffsetDateTime createdAt) {
        static NotificationDto of(Notification n) {
            return new NotificationDto(n.getId(), n.getQuizId(), n.getMessage(), n.isRead(), n.getCreatedAt());
        }
    }

    @Transactional
    public void notify(Long userId, Long quizId, String message) {
        repository.save(new Notification(userId, quizId, message));
        log.info("Notification pour l'utilisateur {} : {}", userId, message);
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> forUser(Long userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(NotificationDto::of).toList();
    }

    @Transactional
    public NotificationDto markRead(Long notificationId, Long currentUserId) {
        Notification n = repository.findById(notificationId)
                .orElseThrow(() -> ApiException.notFound("Notification introuvable"));
        if (!n.getUserId().equals(currentUserId)) {
            throw ApiException.forbidden("Cette notification ne vous appartient pas");
        }
        n.markRead();
        return NotificationDto.of(n);
    }
}
