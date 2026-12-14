package io.spring.infrastructure.mybatis;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.List;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class DateTimeHandlerTest {

  private final DateTimeHandler handler = new DateTimeHandler();

  @Test
  public void should_set_timestamp_with_utc_calendar() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);
    DateTime time = new DateTime(1_600_000_000_000L);

    handler.setParameter(ps, 1, time, null);

    ArgumentCaptor<Timestamp> timestamp = ArgumentCaptor.forClass(Timestamp.class);
    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(ps).setTimestamp(eq(1), timestamp.capture(), calendar.capture());
    Assertions.assertEquals(time.getMillis(), timestamp.getValue().getTime());
    Assertions.assertEquals("UTC", calendar.getValue().getTimeZone().getID());
  }

  @Test
  public void should_set_null_timestamp_for_null_parameter() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);

    handler.setParameter(ps, 2, null, null);

    verify(ps).setTimestamp(eq(2), isNull(), any(Calendar.class));
  }

  @Test
  public void should_use_a_fresh_calendar_for_each_call() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);

    handler.setParameter(ps, 1, new DateTime(), null);
    handler.setParameter(ps, 1, new DateTime(), null);

    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(ps, times(2)).setTimestamp(anyInt(), any(), calendar.capture());
    List<Calendar> calendars = calendar.getAllValues();
    Assertions.assertNotSame(calendars.get(0), calendars.get(1));
  }

  @Test
  public void should_use_a_fresh_utc_calendar_for_each_read() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    CallableStatement cs = mock(CallableStatement.class);

    handler.getResult(rs, "created_at");
    handler.getResult(rs, "created_at");
    handler.getResult(rs, 1);
    handler.getResult(rs, 1);
    handler.getResult(cs, 1);
    handler.getResult(cs, 1);

    ArgumentCaptor<Calendar> byName = ArgumentCaptor.forClass(Calendar.class);
    ArgumentCaptor<Calendar> byIndex = ArgumentCaptor.forClass(Calendar.class);
    ArgumentCaptor<Calendar> callable = ArgumentCaptor.forClass(Calendar.class);
    verify(rs, times(2)).getTimestamp(eq("created_at"), byName.capture());
    verify(rs, times(2)).getTimestamp(eq(1), byIndex.capture());
    verify(cs, times(2)).getTimestamp(eq(1), callable.capture());
    for (ArgumentCaptor<Calendar> captor : List.of(byName, byIndex, callable)) {
      List<Calendar> calendars = captor.getAllValues();
      Assertions.assertNotSame(calendars.get(0), calendars.get(1));
      calendars.forEach(c -> Assertions.assertEquals("UTC", c.getTimeZone().getID()));
    }
  }

  @Test
  public void should_read_result_by_column_name() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    long millis = 1_600_000_000_000L;
    when(rs.getTimestamp(eq("created_at"), any(Calendar.class))).thenReturn(new Timestamp(millis));

    DateTime result = handler.getResult(rs, "created_at");

    Assertions.assertEquals(millis, result.getMillis());
    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(rs).getTimestamp(eq("created_at"), calendar.capture());
    Assertions.assertEquals("UTC", calendar.getValue().getTimeZone().getID());
  }

  @Test
  public void should_return_null_when_column_name_value_is_null() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getTimestamp(eq("created_at"), any(Calendar.class))).thenReturn(null);

    Assertions.assertNull(handler.getResult(rs, "created_at"));
  }

  @Test
  public void should_read_result_by_column_index() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    long millis = 1_600_000_000_000L;
    when(rs.getTimestamp(eq(3), any(Calendar.class))).thenReturn(new Timestamp(millis));

    Assertions.assertEquals(millis, handler.getResult(rs, 3).getMillis());
  }

  @Test
  public void should_return_null_when_column_index_value_is_null() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getTimestamp(eq(3), any(Calendar.class))).thenReturn(null);

    Assertions.assertNull(handler.getResult(rs, 3));
  }

  @Test
  public void should_read_result_from_callable_statement() throws Exception {
    CallableStatement cs = mock(CallableStatement.class);
    long millis = 1_600_000_000_000L;
    when(cs.getTimestamp(eq(1), any(Calendar.class))).thenReturn(new Timestamp(millis));

    Assertions.assertEquals(millis, handler.getResult(cs, 1).getMillis());
  }

  @Test
  public void should_return_null_from_callable_statement_when_value_is_null() throws Exception {
    CallableStatement cs = mock(CallableStatement.class);
    when(cs.getTimestamp(eq(1), any(Calendar.class))).thenReturn(null);

    Assertions.assertNull(handler.getResult(cs, 1));
  }
}
