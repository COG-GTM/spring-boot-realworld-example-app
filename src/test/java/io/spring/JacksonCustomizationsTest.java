package io.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class JacksonCustomizationsTest {
  private final ObjectMapper mapper =
      new ObjectMapper().registerModule(new JacksonCustomizations.RealWorldModules());

  @Test
  public void should_serialize_date_time_as_iso_utc_string() throws Exception {
    DateTime time = new DateTime(2026, 12, 21, 23, 30, 45, 123, DateTimeZone.forOffsetHours(8));

    Assertions.assertEquals("\"2026-12-21T15:30:45.123Z\"", mapper.writeValueAsString(time));
  }

  @Test
  public void should_serialize_null_date_time_as_null() throws Exception {
    Assertions.assertEquals(
        "{\"createdAt\":null}",
        mapper.writeValueAsString(Collections.singletonMap("createdAt", (DateTime) null)));
  }
}
