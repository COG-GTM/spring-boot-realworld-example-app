package io.spring.infrastructure.mybatis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
}
