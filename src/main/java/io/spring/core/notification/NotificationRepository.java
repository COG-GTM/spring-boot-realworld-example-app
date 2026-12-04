package io.spring.core.notification;

import java.util.Optional;

public interface NotificationRepository {
  void save(Notification notification);

  Optional<Notification> findById(String id);

  void markRead(Notification notification);

  int markAllRead(String recipientId);

  void remove(Notification notification);
}
