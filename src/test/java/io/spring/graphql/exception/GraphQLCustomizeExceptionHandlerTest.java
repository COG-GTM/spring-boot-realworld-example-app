package io.spring.graphql.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import graphql.GraphQLError;
import graphql.Scalars;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ExecutionStepInfo;
import graphql.execution.MergedField;
import graphql.execution.ResultPath;
import graphql.language.Field;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingEnvironmentImpl;
import io.spring.api.exception.InvalidAuthenticationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private final GraphQLCustomizeExceptionHandler handler = new GraphQLCustomizeExceptionHandler();

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(new InvalidAuthenticationException(), "/login"));

    assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    assertEquals(1, errors.size());
    GraphQLError error = errors.get(0);
    assertEquals("invalid email or password", error.getMessage());
    assertEquals(List.of("login"), error.getPath());
    assertEquals("UNAUTHENTICATED", error.getExtensions().get("errorType"));
  }

  @Test
  public void should_map_constraint_violation_to_bad_request_with_field_errors() throws Exception {
    ConstraintViolationException cve = violationsFor(new Input("not-an-email", ""));

    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(cve, "/createUser"));

    assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    assertEquals(1, errors.size());
    Map<String, Object> extensions = errors.get(0).getExtensions();
    assertEquals("BAD_REQUEST", extensions.get("errorType"));
    assertEquals(List.of("createUser"), errors.get(0).getPath());
    assertTrue(extensions.containsKey("email"));
    assertTrue(extensions.containsKey("username"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(new IllegalStateException("boom"), "/article"));

    List<GraphQLError> errors = future.get().getErrors();
    assertEquals(1, errors.size());
    assertTrue(errors.get(0).getMessage().contains("boom"));
    assertFalse("UNAUTHENTICATED".equals(errors.get(0).getExtensions().get("errorType")));
  }

  @Test
  public void should_build_error_data_from_constraint_violations() {
    ConstraintViolationException cve = violationsFor(new Input("not-an-email", ""));

    io.spring.graphql.types.Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);

    assertEquals("BAD_REQUEST", error.getMessage());
    assertEquals(2, error.getErrors().size());
  }

  private static DataFetcherExceptionHandlerParameters parameters(Throwable e, String path) {
    DataFetchingEnvironment env =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .mergedField(MergedField.newMergedField(new Field(path.substring(1))).build())
            .executionStepInfo(
                ExecutionStepInfo.newExecutionStepInfo()
                    .type(Scalars.GraphQLString)
                    .path(ResultPath.parse(path))
                    .build())
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(env)
        .exception(e)
        .build();
  }

  private static ConstraintViolationException violationsFor(Input input) {
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      Set<ConstraintViolation<Input>> violations = factory.getValidator().validate(input);
      return new ConstraintViolationException(violations);
    }
  }

  private static class Input {
    @Email private final String email;
    @NotBlank private final String username;

    Input(String email, String username) {
      this.email = email;
      this.username = username;
    }
  }
}
