package dev.devassess.notification.api;

import dev.devassess.notification.app.NotificationService;
import dev.devassess.notification.domain.Notification;
import dev.devassess.notification.domain.Preferences;
import dev.devassess.notification.infra.redis.NotificationStreams;
import dev.devassess.platform.web.Cursor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Everything here belongs to the signed-in user. */
@RestController
class NotificationController {

    record Item(UUID id, String type, Map<String, String> data, Instant createdAt, boolean read) {

        static Item of(Notification n) {
            return new Item(n.id(), n.type(), n.data(), n.createdAt(), n.read());
        }
    }

    record Page(List<Item> items, String nextCursor, int unread) {
    }

    record SavePreferences(@NotNull Boolean emailEnabled,
            @NotNull @Size(max = 20) List<@NotNull @Pattern(regexp = "[A-Z_]{1,40}") String> disabledTypes) {
    }

    /** @param email where emails go to; null if GitHub has not verified any address */
    record MyPreferences(boolean emailEnabled, List<String> disabledTypes, String email) {
    }

    private final NotificationService notifications;
    private final NotificationStreams streams;

    NotificationController(NotificationService notifications, NotificationStreams streams) {
        this.notifications = notifications;
        this.streams = streams;
    }

    @GetMapping("/api/v1/me/notifications")
    Page list(@RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit, @AuthenticationPrincipal Jwt user) {
        UUID before = cursor == null || cursor.isBlank() ? null : Cursor.decode(cursor);
        List<Notification> found = notifications.list(id(user), before, limit + 1);
        boolean more = found.size() > limit;
        List<Notification> items = more ? found.subList(0, limit) : found;
        return new Page(items.stream().map(Item::of).toList(), more ? Cursor.encode(items.getLast().id()) : null,
                notifications.unread(id(user)).unread());
    }

    @GetMapping(path = "/api/v1/me/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> stream(@AuthenticationPrincipal Jwt user) {
        return ResponseEntity.ok().header("X-Accel-Buffering", "no").body(streams.open(id(user)));
    }

    @PostMapping("/api/v1/me/notifications/{id}:read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        notifications.read(id, id(user));
    }

    @PostMapping("/api/v1/me/notifications:readAll")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal Jwt user) {
        notifications.readAll(id(user));
    }

    @GetMapping("/api/v1/me/notification-preferences")
    MyPreferences preferences(@AuthenticationPrincipal Jwt user) {
        Preferences p = notifications.preferences(id(user));
        return new MyPreferences(p.emailEnabled(), p.disabledTypes(), notifications.emailOf(id(user)));
    }

    @PutMapping("/api/v1/me/notification-preferences")
    MyPreferences save(@Valid @RequestBody SavePreferences request, @AuthenticationPrincipal Jwt user) {
        notifications.save(id(user), new Preferences(request.emailEnabled(),
                request.disabledTypes().stream().distinct().toList()));
        return preferences(user);
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
