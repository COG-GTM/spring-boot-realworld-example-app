package io.spring.core.notification;

import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.joda.time.DateTime;

@Getter
@NoArgsConstructor
@EqualsAndHashCode(of = "id")
public class Notification {
  private String id;
  private String recipientId;
  private String actorId;
  private NotificationType type;
  private String articleId;
  private DateTime readAt;
  private DateTime createdAt;

  public Notification(String recipientId, String actorId, NotificationType type, String articleId) {
    this.id = UUID.randomUUID().toString();
    this.recipientId = recipientId;
    this.actorId = actorId;
    this.type = type;
    this.articleId = articleId;
    this.createdAt = new DateTime();
  }

  public boolean isRead() {
    return readAt != null;
  }

  public void markRead() {
    if (readAt == null) {
      readAt = new DateTime();
    }
  }
}
