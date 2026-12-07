package io.spring.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;
import org.springframework.web.context.request.ServletWebRequest;

public class InvalidRequestExceptionTest {

  private static class NonSerializableTarget {
    private String body;

    public String getBody() {
      return body;
    }
  }

  @Test
  public void should_expose_errors_passed_to_constructor() {
    Errors errors = new BeanPropertyBindingResult(new NonSerializableTarget(), "comment");

    InvalidRequestException exception = new InvalidRequestException(errors);

    assertSame(errors, exception.getErrors());
  }

  @Test
  public void should_serialize_with_non_serializable_errors_and_drop_them() throws Exception {
    Errors errors = new BeanPropertyBindingResult(new NonSerializableTarget(), "comment");
    errors.rejectValue("body", "NotBlank", "can't be empty");

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(new InvalidRequestException(errors));
    }
    InvalidRequestException restored;
    try (ObjectInputStream in =
        new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      restored = (InvalidRequestException) in.readObject();
    }

    assertNull(restored.getErrors());
  }

  @Test
  public void should_map_errors_to_422_field_error_response() {
    Errors errors = new BeanPropertyBindingResult(new NonSerializableTarget(), "comment");
    errors.rejectValue("body", "NotBlank", "can't be empty");

    ResponseEntity<Object> response =
        new CustomizeExceptionHandler()
            .handleInvalidRequest(
                new InvalidRequestException(errors),
                new ServletWebRequest(new MockHttpServletRequest()));

    assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
    ErrorResource body = (ErrorResource) response.getBody();
    assertEquals(1, body.getFieldErrors().size());
    FieldErrorResource fieldError = body.getFieldErrors().get(0);
    assertEquals("comment", fieldError.getResource());
    assertEquals("body", fieldError.getField());
    assertEquals("NotBlank", fieldError.getCode());
    assertEquals("can't be empty", fieldError.getMessage());
  }
}
