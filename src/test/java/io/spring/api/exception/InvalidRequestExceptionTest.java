package io.spring.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.validation.Errors;

public class InvalidRequestExceptionTest {

  @Test
  public void should_expose_errors_passed_to_constructor() {
    Errors errors = mock(Errors.class);

    InvalidRequestException exception = new InvalidRequestException(errors);

    assertSame(errors, exception.getErrors());
    assertEquals("", exception.getMessage());
  }

  @Test
  public void should_serialize_with_non_serializable_errors_and_drop_them() throws Exception {
    InvalidRequestException exception = new InvalidRequestException(mock(Errors.class));

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(exception);
    }
    InvalidRequestException restored;
    try (ObjectInputStream in =
        new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      restored = (InvalidRequestException) in.readObject();
    }

    assertNull(restored.getErrors());
    assertEquals("", restored.getMessage());
  }
}
