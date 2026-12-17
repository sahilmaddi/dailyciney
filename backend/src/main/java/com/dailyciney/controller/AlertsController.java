package com.dailyciney.controller;

import com.dailyciney.auth.AuthUser;
import com.dailyciney.dto.SocialDtos.CalendarLinkDto;
import com.dailyciney.dto.SocialDtos.FilmChangeDto;
import com.dailyciney.dto.SocialDtos.NotificationsDto;
import com.dailyciney.model.AppUser;
import com.dailyciney.service.CalendarService;
import com.dailyciney.service.alerts.ChangeHistoryService;
import com.dailyciney.service.alerts.NotificationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Watchlist alerts, the watchlist calendar, and undoing changes. */
@RestController
@RequestMapping("/api")
public class AlertsController {

    private static final MediaType ICS = MediaType.parseMediaType("text/calendar;charset=UTF-8");

    private final NotificationService notifications;
    private final CalendarService calendar;
    private final ChangeHistoryService history;

    public AlertsController(NotificationService notifications, CalendarService calendar, ChangeHistoryService history) {
        this.notifications = notifications;
        this.calendar = calendar;
        this.history = history;
    }

    @GetMapping("/me/notifications")
    public NotificationsDto list(@AuthUser AppUser user, @RequestParam(defaultValue = "30") int limit) {
        return notifications.list(user, limit);
    }

    @GetMapping("/me/notifications/unread")
    public Map<String, Long> unread(@AuthUser AppUser user) {
        return Map.of("unread", notifications.unread(user));
    }

    /** Marks one alert read, or all of them when no id is given. */
    @PostMapping("/me/notifications/read")
    public Map<String, Long> read(@AuthUser AppUser user, @RequestParam(required = false) Long id) {
        notifications.markRead(user, id);
        return Map.of("unread", notifications.unread(user));
    }

    @GetMapping("/me/calendar.ics")
    public ResponseEntity<String> download(@AuthUser AppUser user) {
        return ResponseEntity.ok().contentType(ICS)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"dailyciney-watchlist.ics\"")
                .body(calendar.watchlistIcs(user));
    }

    @PostMapping("/me/calendar/link")
    public CalendarLinkDto link(@AuthUser AppUser user, @RequestParam(defaultValue = "false") boolean reset) {
        return calendar.link(user, reset);
    }

    /** The subscription feed. The secret in the link is the only key, so calendar apps can fetch it. */
    @GetMapping("/calendar/{token}.ics")
    public ResponseEntity<String> feed(@PathVariable String token) {
        return ResponseEntity.ok().contentType(ICS).body(calendar.feed(token));
    }

    @PostMapping("/history/{changeId}/undo")
    public List<FilmChangeDto> undo(@PathVariable Long changeId, @AuthUser AppUser user) {
        long movieId = history.undo(changeId, user);
        return history.history(movieId, user);
    }
}
