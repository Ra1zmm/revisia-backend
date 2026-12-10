package com.revisia.notif;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.revisia.auth.AuthUser;
import com.revisia.common.ApiException;
import com.revisia.notif.NotificationService.NotificationDto;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping("/{userId}")
    public List<NotificationDto> list(@PathVariable Long userId) {
        if (!userId.equals(AuthUser.current().id())) {
            throw ApiException.forbidden("Vous ne pouvez consulter que vos propres notifications");
        }
        return service.forUser(userId);
    }

    @PutMapping("/{id}/read")
    public NotificationDto markRead(@PathVariable Long id) {
        return service.markRead(id, AuthUser.current().id());
    }
}
