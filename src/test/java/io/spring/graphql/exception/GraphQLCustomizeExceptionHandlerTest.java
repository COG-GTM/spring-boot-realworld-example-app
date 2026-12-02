package io.spring.graphql.exception;

import com.netflix.graphql.types.errors.ErrorType;
import graphql.GraphQLError;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ExecutionStepInfo;
import graphql.execution.MergedField;
import graphql.execution.ResultPath;
import graphql.language.Field;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingEnvironmentImpl;
import graphql.schema.GraphQLObjectType;
import io.spring.api.exception.InvalidAuthenticationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {
  private GraphQLCustomizeExceptionHandler handler;

  static class Param {
    @Email private final String email;
    @NotBlank private final String username;

    Param(String email, String username) {
      this.email = email;
      this.username = username;
    }
  }

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
  }

  static class Mutation {
    public void createUser(@Valid Param input) {}
  }

  private DataFetcherExceptionHandlerParameters params(Throwable exception) {
    MergedField field = MergedField.newMergedField(new Field("createUser")).build();
    ExecutionStepInfo stepInfo =
        ExecutionStepInfo.newExecutionStepInfo()
            .type(GraphQLObjectType.newObject().name("Query").build())
            .path(ResultPath.parse("/createUser"))
            .field(field)
            .build();
    DataFetchingEnvironment env =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .executionStepInfo(stepInfo)
            .mergedField(field)
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(env)
        .exception(exception)
        .build();
  }

  @Test
  public void should_return_completed_future_with_unauthenticated_error() throws Exception {
    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(params(new InvalidAuthenticationException()));

    Assertions.assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Assertions.assertEquals(
        ErrorType.UNAUTHENTICATED.name(), errors.get(0).getExtensions().get("errorType"));
    Assertions.assertEquals("invalid email or password", errors.get(0).getMessage());
    Assertions.assertEquals(List.of("createUser"), errors.get(0).getPath());
  }

  @Test
  public void should_map_jakarta_constraint_violations_to_bad_request_extensions()
      throws Exception {
    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    Set<ConstraintViolation<Param>> violations = validator.validate(new Param("not-an-email", ""));
    Assertions.assertFalse(violations.isEmpty());

    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(params(new ConstraintViolationException(violations)));

    Assertions.assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Map<String, Object> extensions = errors.get(0).getExtensions();
    Assertions.assertEquals(ErrorType.BAD_REQUEST.name(), extensions.get("errorType"));
    Assertions.assertTrue(extensions.containsKey("email"), extensions.toString());
    Assertions.assertTrue(extensions.containsKey("username"), extensions.toString());
  }

  @Test
  public void should_strip_method_and_argument_prefix_from_method_validation_paths()
      throws Exception {
    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    Set<ConstraintViolation<Mutation>> violations =
        validator
            .forExecutables()
            .validateParameters(
                new Mutation(),
                Mutation.class.getMethod("createUser", Param.class),
                new Object[] {new Param("not-an-email", "")});
    Assertions.assertEquals(2, violations.size());
    Assertions.assertTrue(
        violations.stream().allMatch(v -> v.getPropertyPath().toString().startsWith("createUser.")),
        violations.toString());

    ConstraintViolationException exception = new ConstraintViolationException(violations);
    Map<String, Object> extensions =
        handler.handleException(params(exception)).get().getErrors().get(0).getExtensions();
    Assertions.assertTrue(extensions.containsKey("email"), extensions.toString());
    Assertions.assertTrue(extensions.containsKey("username"), extensions.toString());

    List<String> errorKeys =
        GraphQLCustomizeExceptionHandler.getErrorsAsData(exception).getErrors().stream()
            .map(item -> item.getKey())
            .sorted()
            .collect(java.util.stream.Collectors.toList());
    Assertions.assertEquals(List.of("email", "username"), errorKeys);
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(params(new IllegalStateException("boom")));

    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Assertions.assertTrue(errors.get(0).getMessage().contains("boom"), errors.get(0).getMessage());
  }
}
