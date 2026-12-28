package io.spring.infrastructure.mybatis;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.repository.MyBatisArticleRepository;
import io.spring.infrastructure.repository.MyBatisUserRepository;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Calendar;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import({MyBatisArticleRepository.class, MyBatisUserRepository.class})
public class DateTimeHandlerTest extends DbTestBase {
  @Autowired private ArticleRepository articleRepository;

  @Autowired private UserRepository userRepository;

  private final DateTimeHandler handler = new DateTimeHandler();

  @Test
  public void should_round_trip_date_time_through_sqlite_without_losing_precision() {
    User user = new User("aisensiy@gmail.com", "aisensiy", "123", "bio", "default");
    userRepository.save(user);
    DateTime createdAt =
        new DateTime(2020, 1, 2, 11, 4, 5, 678, DateTimeZone.forID("Asia/Shanghai"));
    Article article =
        new Article("test", "desc", "body", Arrays.asList("java"), user.getId(), createdAt);
    articleRepository.save(article);

    Article fetched = articleRepository.findById(article.getId()).get();

    Assertions.assertEquals(createdAt.getMillis(), fetched.getCreatedAt().getMillis());
  }

  @Test
  public void should_set_null_timestamp_for_null_parameter() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);

    handler.setParameter(ps, 1, null, null);

    verify(ps).setTimestamp(eq(1), isNull(), any(Calendar.class));
  }

  @Test
  public void should_return_null_for_null_column_values() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    CallableStatement cs = mock(CallableStatement.class);

    Assertions.assertNull(handler.getResult(rs, "created_at"));
    Assertions.assertNull(handler.getResult(rs, 1));
    Assertions.assertNull(handler.getResult(cs, 1));
  }

  @Test
  public void should_convert_timestamps_to_date_time() throws Exception {
    long millis = 1577934245678L;
    ResultSet rs = mock(ResultSet.class);
    CallableStatement cs = mock(CallableStatement.class);
    when(rs.getTimestamp(eq("created_at"), any(Calendar.class))).thenReturn(new Timestamp(millis));
    when(rs.getTimestamp(eq(1), any(Calendar.class))).thenReturn(new Timestamp(millis));
    when(cs.getTimestamp(eq(1), any(Calendar.class))).thenReturn(new Timestamp(millis));

    Assertions.assertEquals(millis, handler.getResult(rs, "created_at").getMillis());
    Assertions.assertEquals(millis, handler.getResult(rs, 1).getMillis());
    Assertions.assertEquals(millis, handler.getResult(cs, 1).getMillis());
  }
}
