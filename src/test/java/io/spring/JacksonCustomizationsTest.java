package io.spring;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringWriter;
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
    StringWriter writer = new StringWriter();
    try (JsonGenerator generator = mapper.getFactory().createGenerator(writer)) {
      new JacksonCustomizations.DateTimeSerializer()
          .serialize(null, generator, mapper.getSerializerProvider());
    }

    Assertions.assertEquals("null", writer.toString());
  }
}
