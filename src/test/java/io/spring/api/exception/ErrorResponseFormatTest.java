package io.spring.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.MapBindingResult;
import org.springframework.web.context.request.ServletWebRequest;

// Covers the RealWorld error body {"errors": {"field": ["message", ...]}} produced by
// ErrorResourceSerializer and CustomizeExceptionHandler.handleInvalidRequest (api/exception).
public class ErrorResponseFormatTest {
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  public void serializer_groups_messages_by_field() throws Exception {
    ErrorResource resource =
        new ErrorResource(
            Arrays.asList(
                new FieldErrorResource("user", "email", "NotBlank", "can't be empty"),
                new FieldErrorResource("user", "email", "Email", "should be an email"),
                new FieldErrorResource("user", "username", "NotBlank", "can't be empty")));

    JsonNode json = mapper.readTree(mapper.writeValueAsString(resource));

    assertEquals(1, json.size());
    JsonNode errors = json.get("errors");
    assertEquals(2, errors.size());
    assertEquals("can't be empty", errors.get("email").get(0).asText());
    assertEquals("should be an email", errors.get("email").get(1).asText());
    assertEquals("can't be empty", errors.get("username").get(0).asText());
  }

  @Test
  public void serializer_writes_empty_errors_object_when_no_field_errors() throws Exception {
    String json = mapper.writeValueAsString(new ErrorResource(Collections.emptyList()));

    assertEquals("{\"errors\":{}}", json);
  }

  @Test
  public void invalid_request_exception_maps_to_422_with_field_errors() throws Exception {
    MapBindingResult bindingResult = new MapBindingResult(new HashMap<>(), "user");
    bindingResult.rejectValue("email", "DUPLICATED", "duplicated email");
    bindingResult.rejectValue("username", "NotBlank", "can't be empty");

    ResponseEntity<Object> response =
        new CustomizeExceptionHandler()
            .handleInvalidRequest(
                new InvalidRequestException(bindingResult),
                new ServletWebRequest(new MockHttpServletRequest()));

    assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
    assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
    ErrorResource body = (ErrorResource) response.getBody();
    FieldErrorResource first = body.getFieldErrors().get(0);
    assertEquals("user", first.getResource());
    assertEquals("email", first.getField());
    assertEquals("DUPLICATED", first.getCode());
    assertEquals("duplicated email", first.getMessage());
    JsonNode json = mapper.readTree(mapper.writeValueAsString(body));
    assertEquals("can't be empty", json.get("errors").get("username").get(0).asText());
  }
}
