package io.spring.graphql.exception;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import graphql.GraphQLError;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ResultPath;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingEnvironmentImpl;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.graphql.types.Error;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private GraphQLCustomizeExceptionHandler handler;
  private Validator validator;

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
    validator = Validation.buildDefaultValidatorFactory().getValidator();
  }

  private DataFetcherExceptionHandlerParameters params(Throwable exception) {
    DataFetchingEnvironment env = mock(DataFetchingEnvironment.class);
    DataFetcherExceptionHandlerParameters parameters =
        mock(DataFetcherExceptionHandlerParameters.class);
    when(parameters.getException()).thenReturn(exception);
    when(parameters.getPath()).thenReturn(ResultPath.parse("/createUser"));
    when(parameters.getDataFetchingEnvironment()).thenReturn(env);
    return parameters;
  }

  static class UserInput {
    @Email String email = "not-an-email";
    @NotBlank String username = "";
    @NotBlank String password = "123";
  }

  static class UserApi {
    public void createUser(@Valid UserInput input) {}
  }

  private ConstraintViolationException invalidUserInput() throws NoSuchMethodException {
    UserApi api = new UserApi();
    Method method = UserApi.class.getMethod("createUser", UserInput.class);
    Set<ConstraintViolation<UserApi>> violations =
        validator.forExecutables().validateParameters(api, method, new Object[] {new UserInput()});
    return new ConstraintViolationException(violations);
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(params(new InvalidAuthenticationException())).get();

    Assertions.assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    Assertions.assertEquals("invalid email or password", error.getMessage());
    Assertions.assertEquals(List.of("createUser"), error.getPath());
    Assertions.assertEquals("UNAUTHENTICATED", error.getExtensions().get("errorType"));
  }

  @Test
  public void should_map_constraint_violation_to_bad_request_with_field_errors() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(params(invalidUserInput())).get();

    Assertions.assertEquals(1, result.getErrors().size());
    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    Assertions.assertEquals("BAD_REQUEST", extensions.get("errorType"));
    Assertions.assertTrue(extensions.containsKey("email"));
    Assertions.assertTrue(extensions.containsKey("username"));
    Assertions.assertFalse(extensions.containsKey("password"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    DataFetchingEnvironment env =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .executionStepInfo(
                graphql.execution.ExecutionStepInfo.newExecutionStepInfo()
                    .type(graphql.Scalars.GraphQLString)
                    .path(ResultPath.parse("/articles"))
                    .build())
            .build();
    DataFetcherExceptionHandlerParameters parameters =
        DataFetcherExceptionHandlerParameters.newExceptionParameters()
            .dataFetchingEnvironment(env)
            .exception(new IllegalStateException("boom"))
            .build();

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters).get();

    Assertions.assertEquals(1, result.getErrors().size());
    Assertions.assertEquals("INTERNAL", result.getErrors().get(0).getExtensions().get("errorType"));
  }

  @Test
  public void should_build_error_data_from_constraint_violations() throws Exception {
    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(invalidUserInput());

    Assertions.assertEquals("BAD_REQUEST", error.getMessage());
    Assertions.assertEquals(2, error.getErrors().size());
    Assertions.assertTrue(error.getErrors().stream().anyMatch(e -> e.getKey().equals("email")));
    Assertions.assertTrue(error.getErrors().stream().anyMatch(e -> e.getKey().equals("username")));
  }
}
