package io.spring;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringWriter;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class JacksonCustomizationsTest {
  private ObjectMapper objectMapper;

  @BeforeEach
  public void setUp() {
    objectMapper = new ObjectMapper();
    objectMapper.registerModule(new JacksonCustomizations.RealWorldModules());
  }

  @Test
  public void should_serialize_date_time_as_utc_iso_string() throws Exception {
    DateTime time = new DateTime(2020, 1, 2, 11, 4, 5, 678, DateTimeZone.forID("Asia/Shanghai"));

    String json = objectMapper.writeValueAsString(time);

    Assertions.assertEquals("\"2020-01-02T03:04:05.678Z\"", json);
  }

  @Test
  public void should_serialize_null_date_time_as_null() throws Exception {
    StringWriter writer = new StringWriter();
    JsonGenerator gen = objectMapper.getFactory().createGenerator(writer);

    new JacksonCustomizations.DateTimeSerializer()
        .serialize(null, gen, objectMapper.getSerializerProvider());
    gen.flush();

    Assertions.assertEquals("null", writer.toString());
  }
}
