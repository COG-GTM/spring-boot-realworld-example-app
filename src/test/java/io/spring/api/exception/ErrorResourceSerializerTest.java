package io.spring.api.exception;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.core.JsonGenerator;
import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.Test;

public class ErrorResourceSerializerTest {

  @Test
  public void should_propagate_write_failures() throws IOException {
    JsonGenerator gen = mock(JsonGenerator.class);
    doThrow(new IOException("broken pipe")).when(gen).writeString(anyString());
    ErrorResource errors =
        new ErrorResource(
            Collections.singletonList(
                new FieldErrorResource("comment", "body", "NotBlank", "can't be empty")));

    assertThrows(
        IOException.class, () -> new ErrorResourceSerializer().serialize(errors, gen, null));
  }
}
