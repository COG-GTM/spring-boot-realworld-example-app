package io.spring.infrastructure.mybatis.mapper;

import io.spring.core.notification.Notification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.joda.time.DateTime;

@Mapper
public interface NotificationMapper {
  void insert(@Param("notification") Notification notification);

  Notification findById(@Param("id") String id);

  void markRead(@Param("id") String id, @Param("readAt") DateTime readAt);

  int markAllRead(@Param("recipientId") String recipientId, @Param("readAt") DateTime readAt);

  void delete(@Param("id") String id);
}
