package io.spring.graphql.exception;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import graphql.GraphQLError;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ExecutionStepInfo;
import graphql.execution.MergedField;
import graphql.execution.ResultPath;
import graphql.language.Field;
import graphql.schema.DataFetchingEnvironment;
import io.spring.api.exception.InvalidAuthenticationException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private GraphQLCustomizeExceptionHandler handler;
  private DataFetchingEnvironment environment;

  static class SampleInput {
    @NotBlank(message = "can't be empty")
    private final String username;

    @Email(message = "should be an email")
    private final String email;

    SampleInput(String username, String email) {
      this.username = username;
      this.email = email;
    }
  }

  static class SampleService {
    public void create(@Valid SampleInput input) {}
  }

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
    ExecutionStepInfo stepInfo = mock(ExecutionStepInfo.class);
    when(stepInfo.getPath()).thenReturn(ResultPath.parse("/login"));
    environment = mock(DataFetchingEnvironment.class);
    when(environment.getExecutionStepInfo()).thenReturn(stepInfo);
    when(environment.getField()).thenReturn(Field.newField("login").build());
    when(environment.getMergedField())
        .thenReturn(MergedField.newMergedField(Field.newField("login").build()).build());
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(new InvalidAuthenticationException()));

    Assertions.assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Assertions.assertEquals("invalid email or password", errors.get(0).getMessage());
    Assertions.assertEquals(List.of("login"), errors.get(0).getPath());
    Assertions.assertEquals("UNAUTHENTICATED", errors.get(0).getExtensions().get("errorType"));
  }

  @Test
  public void should_map_constraint_violations_to_field_errors() throws Exception {
    ConstraintViolationException exception;
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      SampleService service = new SampleService();
      exception =
          new ConstraintViolationException(
              factory
                  .getValidator()
                  .forExecutables()
                  .validateParameters(
                      service,
                      SampleService.class.getDeclaredMethod("create", SampleInput.class),
                      new Object[] {new SampleInput("", "not-an-email")}));
    }

    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(exception));

    Assertions.assertTrue(future.isDone());
    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Assertions.assertEquals(List.of("login"), errors.get(0).getPath());
    Assertions.assertEquals(
        List.of("can't be empty"), errors.get(0).getExtensions().get("username"));
    Assertions.assertEquals(
        List.of("should be an email"), errors.get(0).getExtensions().get("email"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    RuntimeException exception = new IllegalStateException("boom");

    CompletableFuture<DataFetcherExceptionHandlerResult> future =
        handler.handleException(parameters(exception));

    List<GraphQLError> errors = future.get().getErrors();
    Assertions.assertEquals(1, errors.size());
    Assertions.assertTrue(
        errors.get(0).getMessage().contains("boom"), () -> errors.get(0).getMessage());
    Assertions.assertEquals(List.of("login"), errors.get(0).getPath());
    Assertions.assertEquals("INTERNAL", errors.get(0).getExtensions().get("errorType"));
  }

  private DataFetcherExceptionHandlerParameters parameters(Throwable exception) {
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(environment)
        .exception(exception)
        .build();
  }
}
