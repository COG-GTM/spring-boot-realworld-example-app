package io.spring.infrastructure.notification;

import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.notification.NotificationType;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.mybatis.mapper.NotificationMapper;
import io.spring.infrastructure.repository.MyBatisNotificationRepository;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import({MyBatisNotificationRepository.class})
public class MyBatisNotificationRepositoryTest extends DbTestBase {
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private NotificationMapper notificationMapper;

  @Test
  public void should_create_and_fetch_notification_success() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.COMMENT, "article");
    notificationRepository.save(notification);

    Optional<Notification> optional = notificationRepository.findById(notification.getId());
    Assertions.assertTrue(optional.isPresent());
    Notification fetched = optional.get();
    Assertions.assertEquals(notification, fetched);
    Assertions.assertEquals("recipient", fetched.getRecipientId());
    Assertions.assertEquals("actor", fetched.getActorId());
    Assertions.assertEquals(NotificationType.COMMENT, fetched.getType());
    Assertions.assertEquals("article", fetched.getArticleId());
    Assertions.assertNull(fetched.getReadAt());
    Assertions.assertNotNull(fetched.getCreatedAt());
  }

  @Test
  public void should_save_notification_without_article() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FOLLOW, null);
    notificationRepository.save(notification);

    Notification fetched = notificationRepository.findById(notification.getId()).get();
    Assertions.assertNull(fetched.getArticleId());
    Assertions.assertEquals(NotificationType.FOLLOW, fetched.getType());
  }

  @Test
  public void should_mark_notification_read() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FAVORITE, "article");
    notificationRepository.save(notification);

    notificationRepository.markRead(notification);

    Notification fetched = notificationRepository.findById(notification.getId()).get();
    Assertions.assertTrue(fetched.isRead());
    Assertions.assertNotNull(fetched.getReadAt());
  }

  @Test
  public void should_mark_all_unread_notifications_of_recipient_read() {
    Notification first = new Notification("recipient", "a1", NotificationType.FOLLOW, null);
    Notification second = new Notification("recipient", "a2", NotificationType.FOLLOW, null);
    Notification other = new Notification("other", "a1", NotificationType.FOLLOW, null);
    notificationRepository.save(first);
    notificationRepository.save(second);
    notificationRepository.save(other);
    notificationRepository.markRead(first);

    Assertions.assertEquals(1, notificationRepository.markAllRead("recipient"));

    Assertions.assertTrue(notificationRepository.findById(second.getId()).get().isRead());
    Assertions.assertFalse(notificationRepository.findById(other.getId()).get().isRead());
  }

  @Test
  public void should_remove_notification_success() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FOLLOW, null);
    notificationRepository.save(notification);

    notificationRepository.remove(notification);

    Assertions.assertFalse(notificationRepository.findById(notification.getId()).isPresent());
  }

  @Test
  public void should_not_overwrite_read_at_of_already_read_notification() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FOLLOW, null);
    notificationRepository.save(notification);
    Notification staleCopy = notificationRepository.findById(notification.getId()).get();
    DateTime firstReadAt = new DateTime().minusDays(1);
    notificationMapper.markRead(notification.getId(), firstReadAt);

    notificationRepository.markRead(staleCopy);

    Assertions.assertEquals(
        firstReadAt.getMillis(),
        notificationRepository.findById(notification.getId()).get().getReadAt().getMillis());
  }

  @Test
  public void should_return_zero_when_no_unread_notifications() {
    Assertions.assertEquals(0, notificationRepository.markAllRead("nobody"));
  }
}
