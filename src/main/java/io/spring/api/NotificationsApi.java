package io.spring.api;

import io.spring.api.exception.NoAuthorizationException;
import io.spring.api.exception.ResourceNotFoundException;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.DateTimeCursor;
import io.spring.application.NotificationQueryService;
import io.spring.application.PageCursor;
import io.spring.application.data.NotificationData;
import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.user.User;
import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import org.joda.time.DateTime;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(path = "/notifications")
@AllArgsConstructor
public class NotificationsApi {
  private NotificationQueryService notificationQueryService;
  private NotificationRepository notificationRepository;

  @GetMapping
  public ResponseEntity getNotifications(
      @RequestParam(value = "limit", defaultValue = "20") int limit,
      @RequestParam(value = "after", required = false) String after,
      @RequestParam(value = "before", required = false) String before,
      @AuthenticationPrincipal User user) {
    CursorPageParameter<DateTime> page;
    try {
      page =
          before != null
              ? new CursorPageParameter<>(DateTimeCursor.parse(before), limit, Direction.PREV)
              : new CursorPageParameter<>(DateTimeCursor.parse(after), limit, Direction.NEXT);
    } catch (NumberFormatException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
    }
    CursorPager<NotificationData> pager = notificationQueryService.findByRecipient(user, page);
    Map<String, Object> pageInfo = new HashMap<>();
    pageInfo.put("hasNext", pager.hasNext());
    pageInfo.put("hasPrevious", pager.hasPrevious());
    pageInfo.put("startCursor", cursorString(pager.getStartCursor()));
    pageInfo.put("endCursor", cursorString(pager.getEndCursor()));
    Map<String, Object> body = new HashMap<>();
    body.put("notifications", pager.getData());
    body.put("pageInfo", pageInfo);
    return ResponseEntity.ok(body);
  }

  @GetMapping(path = "unread-count")
  public ResponseEntity unreadCount(@AuthenticationPrincipal User user) {
    Map<String, Object> body = new HashMap<>();
    body.put("count", notificationQueryService.countUnread(user));
    return ResponseEntity.ok(body);
  }

  @PostMapping(path = "{id}/read")
  public ResponseEntity markRead(
      @PathVariable("id") String id, @AuthenticationPrincipal User user) {
    Notification notification =
        notificationRepository.findById(id).orElseThrow(ResourceNotFoundException::new);
    if (!notification.getRecipientId().equals(user.getId())) {
      throw new NoAuthorizationException();
    }
    notificationRepository.markRead(notification);
    Map<String, Object> body = new HashMap<>();
    body.put(
        "notification",
        notificationQueryService.findById(id, user).orElseThrow(ResourceNotFoundException::new));
    return ResponseEntity.ok(body);
  }

  @PostMapping(path = "read")
  public ResponseEntity markAllRead(@AuthenticationPrincipal User user) {
    Map<String, Object> body = new HashMap<>();
    body.put("updated", notificationRepository.markAllRead(user.getId()));
    return ResponseEntity.ok(body);
  }

  private String cursorString(PageCursor cursor) {
    return cursor == null ? null : cursor.toString();
  }
}
