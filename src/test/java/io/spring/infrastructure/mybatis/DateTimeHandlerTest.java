package io.spring.infrastructure.mybatis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class DateTimeHandlerTest {
  private final DateTimeHandler handler = new DateTimeHandler();

  @Test
  public void should_pass_a_new_utc_calendar_to_each_set_parameter_call() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);
    DateTime time = new DateTime(1_700_000_000_000L);

    handler.setParameter(ps, 1, time, null);
    handler.setParameter(ps, 2, time, null);

    ArgumentCaptor<Calendar> calendars = ArgumentCaptor.forClass(Calendar.class);
    verify(ps, times(2)).setTimestamp(anyInt(), any(Timestamp.class), calendars.capture());
    List<Calendar> captured = calendars.getAllValues();
    assertNotSame(captured.get(0), captured.get(1));
    captured.forEach(c -> assertEquals("UTC", c.getTimeZone().getID()));
  }

  @Test
  public void should_pass_a_new_utc_calendar_to_each_get_result_call() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    Timestamp timestamp = new Timestamp(1_700_000_000_000L);
    when(rs.getTimestamp(eq("created_at"), any(Calendar.class))).thenReturn(timestamp);

    assertEquals(new DateTime(timestamp.getTime()), handler.getResult(rs, "created_at"));
    handler.getResult(rs, "created_at");

    ArgumentCaptor<Calendar> calendars = ArgumentCaptor.forClass(Calendar.class);
    verify(rs, times(2)).getTimestamp(eq("created_at"), calendars.capture());
    List<Calendar> captured = calendars.getAllValues();
    assertNotSame(captured.get(0), captured.get(1));
    captured.forEach(c -> assertEquals("UTC", c.getTimeZone().getID()));
  }

  @Test
  public void should_set_null_timestamp_with_utc_calendar_for_null_parameter() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);

    handler.setParameter(ps, 1, null, null);

    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(ps).setTimestamp(eq(1), eq(null), calendar.capture());
    assertEquals("UTC", calendar.getValue().getTimeZone().getID());
  }

  @Test
  public void should_read_result_by_column_index_with_utc_calendar() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    Timestamp timestamp = new Timestamp(1_700_000_000_000L);
    when(rs.getTimestamp(eq(3), any(Calendar.class))).thenReturn(timestamp);

    assertEquals(new DateTime(timestamp.getTime()), handler.getResult(rs, 3));

    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(rs).getTimestamp(eq(3), calendar.capture());
    assertEquals("UTC", calendar.getValue().getTimeZone().getID());
  }

  @Test
  public void should_read_callable_statement_result_with_utc_calendar() throws Exception {
    CallableStatement cs = mock(CallableStatement.class);
    Timestamp timestamp = new Timestamp(1_700_000_000_000L);
    when(cs.getTimestamp(eq(2), any(Calendar.class))).thenReturn(timestamp);

    assertEquals(new DateTime(timestamp.getTime()), handler.getResult(cs, 2));

    ArgumentCaptor<Calendar> calendar = ArgumentCaptor.forClass(Calendar.class);
    verify(cs).getTimestamp(eq(2), calendar.capture());
    assertEquals("UTC", calendar.getValue().getTimeZone().getID());
  }

  @Test
  public void should_return_null_when_stored_timestamp_is_null() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    CallableStatement cs = mock(CallableStatement.class);
    when(rs.getTimestamp(anyString(), any(Calendar.class))).thenReturn(null);
    when(rs.getTimestamp(anyInt(), any(Calendar.class))).thenReturn(null);
    when(cs.getTimestamp(anyInt(), any(Calendar.class))).thenReturn(null);

    assertNull(handler.getResult(rs, "created_at"));
    assertNull(handler.getResult(rs, 1));
    assertNull(handler.getResult(cs, 1));
    verify(rs).getTimestamp(eq("created_at"), any(Calendar.class));
    verify(rs).getTimestamp(eq(1), any(Calendar.class));
    verify(cs).getTimestamp(eq(1), any(Calendar.class));
  }
}
