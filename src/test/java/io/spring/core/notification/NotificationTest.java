package io.spring.core.notification;

import org.joda.time.DateTimeUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class NotificationTest {
  @Test
  public void should_create_unread_notification_with_id_and_created_at() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.COMMENT, "article");

    Assertions.assertNotNull(notification.getId());
    Assertions.assertNotNull(notification.getCreatedAt());
    Assertions.assertNull(notification.getReadAt());
    Assertions.assertFalse(notification.isRead());
  }

  @Test
  public void should_keep_first_read_at_when_marked_read_twice() {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FOLLOW, null);

    try {
      DateTimeUtils.setCurrentMillisFixed(1000L);
      notification.markRead();
      DateTimeUtils.setCurrentMillisFixed(2000L);
      notification.markRead();
    } finally {
      DateTimeUtils.setCurrentMillisSystem();
    }

    Assertions.assertTrue(notification.isRead());
    Assertions.assertEquals(1000L, notification.getReadAt().getMillis());
  }

  @Test
  public void should_generate_unique_ids() {
    Assertions.assertNotEquals(
        new Notification("recipient", "actor", NotificationType.FOLLOW, null),
        new Notification("recipient", "actor", NotificationType.FOLLOW, null));
  }
}
