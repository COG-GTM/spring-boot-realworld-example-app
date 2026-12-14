package io.spring.api.exception;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;

public class InvalidRequestExceptionTest {

  @Test
  public void should_expose_errors() {
    Errors errors = new BeanPropertyBindingResult(new Object(), "target");
    errors.reject("invalid", "invalid request");

    InvalidRequestException exception = new InvalidRequestException(errors);

    Assertions.assertSame(errors, exception.getErrors());
    Assertions.assertEquals("", exception.getMessage());
  }

  @Test
  public void should_serialize_without_errors() throws Exception {
    Errors errors = new BeanPropertyBindingResult(new Object(), "target");
    InvalidRequestException exception = new InvalidRequestException(errors);

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(exception);
    }
    InvalidRequestException restored;
    try (ObjectInputStream in =
        new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      restored = (InvalidRequestException) in.readObject();
    }

    Assertions.assertNull(restored.getErrors());
    Assertions.assertEquals("", restored.getMessage());
  }
}
