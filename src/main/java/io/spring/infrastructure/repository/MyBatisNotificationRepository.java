package io.spring.infrastructure.repository;

import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.infrastructure.mybatis.mapper.NotificationMapper;
import java.util.Optional;
import org.joda.time.DateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisNotificationRepository implements NotificationRepository {
  private final NotificationMapper notificationMapper;

  @Autowired
  public MyBatisNotificationRepository(NotificationMapper notificationMapper) {
    this.notificationMapper = notificationMapper;
  }

  @Override
  public void save(Notification notification) {
    notificationMapper.insert(notification);
  }

  @Override
  public Optional<Notification> findById(String id) {
    return Optional.ofNullable(notificationMapper.findById(id));
  }

  @Override
  public void markRead(Notification notification) {
    notification.markRead();
    notificationMapper.markRead(notification.getId(), notification.getReadAt());
  }

  @Override
  public int markAllRead(String recipientId) {
    return notificationMapper.markAllRead(recipientId, new DateTime());
  }

  @Override
  public void remove(Notification notification) {
    notificationMapper.delete(notification.getId());
  }
}
