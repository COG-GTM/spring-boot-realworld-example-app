package io.spring.infrastructure.mybatis.readservice;

import io.spring.application.CursorPageParameter;
import io.spring.application.data.NotificationData;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.joda.time.DateTime;

@Mapper
public interface NotificationReadService {
  NotificationData findById(@Param("id") String id);

  List<NotificationData> findByRecipientWithCursor(
      @Param("recipientId") String recipientId, @Param("page") CursorPageParameter<DateTime> page);

  int countUnread(@Param("recipientId") String recipientId);
}
