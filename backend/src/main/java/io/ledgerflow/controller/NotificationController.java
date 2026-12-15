package io.ledgerflow.controller;

import io.ledgerflow.repository.NotificationRepository;
import io.ledgerflow.repository.NotificationRepository.Notice;
import java.util.List;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationRepository notifications;
    private final boolean enabled;
    private final boolean demo;

    public NotificationController(NotificationRepository notifications,Environment env) {
        this.notifications=notifications;
        this.demo=env.acceptsProfiles(Profiles.of("demo & !kafka"));
        this.enabled=demo || env.acceptsProfiles(Profiles.of("kafka"));
    }

    public record Inbox(boolean enabled,String delivery,List<Notice> items) {}

    @GetMapping
    public Inbox inbox(@AuthenticationPrincipal Jwt jwt) {
        if (demo) notifications.pending().forEach(notifications::deliver);
        String delivery = demo ? "database" : enabled ? "kafka" : "paused";
        return new Inbox(enabled,delivery,notifications.recent(UUID.fromString(jwt.getSubject())));
    }

    @PatchMapping("/{transactionId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID transactionId) {
        if (!notifications.markRead(UUID.fromString(jwt.getSubject()),transactionId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
