package io.spring.core.notification;

import org.joda.time.DateTime;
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
  public void should_keep_first_read_at_when_marked_read_twice() throws Exception {
    Notification notification =
        new Notification("recipient", "actor", NotificationType.FOLLOW, null);

    notification.markRead();
    DateTime firstReadAt = notification.getReadAt();
    Thread.sleep(5);
    notification.markRead();

    Assertions.assertTrue(notification.isRead());
    Assertions.assertEquals(firstReadAt, notification.getReadAt());
  }

  @Test
  public void should_generate_unique_ids() {
    Assertions.assertNotEquals(
        new Notification("recipient", "actor", NotificationType.FOLLOW, null),
        new Notification("recipient", "actor", NotificationType.FOLLOW, null));
  }
}
