package io.spring.api.exception;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

public class ErrorResourceSerializerTest {
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  public void should_group_messages_by_field() throws Exception {
    ErrorResource errorResource =
        new ErrorResource(
            Arrays.asList(
                new FieldErrorResource("user", "email", "NotBlank", "can't be empty"),
                new FieldErrorResource("user", "email", "Email", "should be an email"),
                new FieldErrorResource("user", "username", "DUPLICATED", "duplicated username")));

    JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(errorResource));

    JsonNode errors = json.get("errors");
    assertThat(errors.size(), is(2));
    assertThat(errors.get("email").size(), is(2));
    assertThat(errors.get("email").get(0).asText(), is("can't be empty"));
    assertThat(errors.get("email").get(1).asText(), is("should be an email"));
    assertThat(errors.get("username").size(), is(1));
    assertThat(errors.get("username").get(0).asText(), is("duplicated username"));
  }

  @Test
  public void should_write_empty_errors_object_when_no_field_errors() throws Exception {
    String json = objectMapper.writeValueAsString(new ErrorResource(Collections.emptyList()));

    assertThat(json, is("{\"errors\":{}}"));
  }

  @Test
  public void should_propagate_io_exception_from_generator() throws Exception {
    JsonGenerator gen = mock(JsonGenerator.class);
    IOException failure = new IOException("broken pipe");
    doThrow(failure).when(gen).writeString(anyString());
    ErrorResource errorResource =
        new ErrorResource(
            Collections.singletonList(
                new FieldErrorResource("user", "email", "NotBlank", "can't be empty")));

    IOException thrown =
        assertThrows(
            IOException.class,
            () ->
                new ErrorResourceSerializer()
                    .serialize(errorResource, gen, mock(SerializerProvider.class)));

    assertSame(failure, thrown);
    verify(gen, never()).writeEndArray();
  }
}
