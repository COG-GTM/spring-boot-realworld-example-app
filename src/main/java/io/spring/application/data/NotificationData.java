package io.spring.application.data;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.spring.application.DateTimeCursor;
import io.spring.application.Node;
import io.spring.core.notification.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.joda.time.DateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationData implements Node {
  private String id;
  private NotificationType type;
  private DateTime readAt;
  private DateTime createdAt;

  @JsonProperty("actor")
  private ProfileData profileData;

  private NotificationArticleData article;

  @JsonProperty("read")
  public boolean isRead() {
    return readAt != null;
  }

  @Override
  public DateTimeCursor getCursor() {
    return new DateTimeCursor(createdAt);
  }
}
