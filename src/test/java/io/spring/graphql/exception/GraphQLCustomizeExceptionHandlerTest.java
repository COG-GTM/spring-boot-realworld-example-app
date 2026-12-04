package io.spring.graphql.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import graphql.GraphQLError;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ResultPath;
import graphql.language.SourceLocation;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.graphql.types.Error;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {
  private static ValidatorFactory validatorFactory;
  private static Validator validator;
  private GraphQLCustomizeExceptionHandler handler;
  private DataFetcherExceptionHandlerParameters parameters;

  static class Input {
    @NotBlank(message = "can't be empty")
    String username;

    @Email(message = "should be an email")
    String email;

    Input(String username, String email) {
      this.username = username;
      this.email = email;
    }
  }

  static class InputService {
    public void create(@Valid Input input) {}
  }

  @BeforeAll
  public static void initValidator() {
    validatorFactory = Validation.buildDefaultValidatorFactory();
    validator = validatorFactory.getValidator();
  }

  @AfterAll
  public static void closeValidator() {
    validatorFactory.close();
  }

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
    parameters = mock(DataFetcherExceptionHandlerParameters.class);
    when(parameters.getPath()).thenReturn(ResultPath.parse("/createUser"));
    when(parameters.getSourceLocation()).thenReturn(new SourceLocation(1, 1));
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    when(parameters.getException()).thenReturn(new InvalidAuthenticationException());

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertEquals("invalid email or password", error.getMessage());
    assertEquals("UNAUTHENTICATED", error.getExtensions().get("errorType"));
    assertEquals(Arrays.asList("createUser"), error.getPath());
  }

  @Test
  public void should_map_constraint_violation_to_bad_request_with_field_errors() throws Exception {
    ConstraintViolationException cve =
        new ConstraintViolationException(validator.validate(new Input("", "not-an-email")));
    when(parameters.getException()).thenReturn(cve);

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters).get();

    assertEquals(1, result.getErrors().size());
    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    assertEquals("BAD_REQUEST", extensions.get("errorType"));
    assertEquals(List.of("can't be empty"), extensions.get("username"));
    assertEquals(List.of("should be an email"), extensions.get("email"));
  }

  @Test
  public void should_strip_method_and_parameter_prefix_from_violation_path() throws Exception {
    ConstraintViolationException cve =
        new ConstraintViolationException(
            validator
                .forExecutables()
                .validateParameters(
                    new InputService(),
                    InputService.class.getMethod("create", Input.class),
                    new Object[] {new Input("", "valid@email.com")}));
    when(parameters.getException()).thenReturn(cve);

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters).get();

    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    assertEquals(List.of("can't be empty"), extensions.get("username"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    when(parameters.getException()).thenReturn(new IllegalStateException("boom"));

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertTrue(error.getMessage().contains("boom"));
    assertEquals("INTERNAL", error.getExtensions().get("errorType"));
  }

  @Test
  public void should_convert_constraint_violation_to_error_data() {
    ConstraintViolationException cve =
        new ConstraintViolationException(validator.validate(new Input("", "valid@email.com")));

    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);

    assertEquals("BAD_REQUEST", error.getMessage());
    assertEquals(1, error.getErrors().size());
    assertEquals("username", error.getErrors().get(0).getKey());
    assertEquals(List.of("can't be empty"), error.getErrors().get(0).getValue());
  }
}
