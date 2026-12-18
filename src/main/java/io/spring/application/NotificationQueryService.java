package io.spring.application;

import io.spring.application.data.NotificationData;
import io.spring.core.user.User;
import io.spring.infrastructure.mybatis.readservice.NotificationReadService;
import io.spring.infrastructure.mybatis.readservice.UserRelationshipQueryService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import org.joda.time.DateTime;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
public class NotificationQueryService {
  private NotificationReadService notificationReadService;
  private UserRelationshipQueryService userRelationshipQueryService;

  public Optional<NotificationData> findById(String id, User user) {
    NotificationData notificationData = notificationReadService.findById(id);
    if (notificationData == null) {
      return Optional.empty();
    }
    fillActorFollowing(Collections.singletonList(notificationData), user);
    return Optional.of(notificationData);
  }

  public CursorPager<NotificationData> findByRecipient(
      User user, CursorPageParameter<DateTime> page) {
    List<NotificationData> notifications =
        notificationReadService.findByRecipientWithCursor(user.getId(), page);
    if (notifications.isEmpty()) {
      return new CursorPager<>(new ArrayList<>(), page.getDirection(), false);
    }
    fillActorFollowing(notifications, user);
    boolean hasExtra = notifications.size() > page.getLimit();
    if (hasExtra) {
      notifications.remove(page.getLimit());
    }
    if (!page.isNext()) {
      Collections.reverse(notifications);
    }
    return new CursorPager<>(notifications, page.getDirection(), hasExtra);
  }

  public int countUnread(User user) {
    return notificationReadService.countUnread(user.getId());
  }

  private void fillActorFollowing(List<NotificationData> notifications, User user) {
    Set<String> followingActors =
        userRelationshipQueryService.followingAuthors(
            user.getId(),
            notifications.stream()
                .map(notificationData -> notificationData.getProfileData().getId())
                .collect(Collectors.toList()));
    notifications.forEach(
        notificationData -> {
          if (followingActors.contains(notificationData.getProfileData().getId())) {
            notificationData.getProfileData().setFollowing(true);
          }
        });
  }
}
