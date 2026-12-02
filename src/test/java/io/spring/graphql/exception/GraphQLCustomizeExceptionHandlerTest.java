package io.spring.graphql.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.netflix.graphql.types.errors.ErrorType;
import com.netflix.graphql.types.errors.TypedGraphQLError;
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
import io.spring.graphql.types.Error;
import io.spring.graphql.types.ErrorItem;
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

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(new InvalidAuthenticationException())).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertTrue(error instanceof TypedGraphQLError);
    assertEquals(ErrorType.UNAUTHENTICATED, error.getErrorType());
    assertEquals("invalid email or password", error.getMessage());
    assertEquals(List.of("login"), error.getPath());
  }

  @Test
  @SuppressWarnings("unchecked")
  public void should_map_constraint_violation_to_bad_request_with_field_errors() throws Exception {
    ConstraintViolationException cve = methodViolations(new Param("not-an-email", ""));

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters(cve)).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertEquals(ErrorType.BAD_REQUEST, error.getErrorType());
    assertEquals(List.of("login"), error.getPath());
    Map<String, Object> extensions = error.getExtensions();
    assertEquals(List.of("should be an email"), extensions.get("email"));
    assertEquals(List.of("can't be empty"), extensions.get("username"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(new IllegalStateException("boom"))).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertEquals(ErrorType.INTERNAL, error.getErrorType());
    assertTrue(error.getMessage().contains("boom"));
    assertEquals(List.of("login"), error.getPath());
  }

  @Test
  public void should_convert_bean_violations_to_error_data() {
    Set<ConstraintViolation<Param>> violations = validator.validate(new Param("bad", ""));
    ConstraintViolationException cve = new ConstraintViolationException(violations);

    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);

    assertEquals("BAD_REQUEST", error.getMessage());
    assertEquals(2, error.getErrors().size());
    Map<String, List<String>> items =
        Map.of(
            itemFor(error, "email").getKey(), itemFor(error, "email").getValue(),
            itemFor(error, "username").getKey(), itemFor(error, "username").getValue());
    assertEquals(List.of("should be an email"), items.get("email"));
    assertEquals(List.of("can't be empty"), items.get("username"));
  }

  private ErrorItem itemFor(Error error, String key) {
    return error.getErrors().stream()
        .filter(item -> item.getKey().equals(key))
        .findFirst()
        .orElseThrow(() -> new AssertionError("missing error item " + key));
  }

  private ConstraintViolationException methodViolations(Param param) throws Exception {
    Method method = Service.class.getMethod("create", Param.class);
    Set<ConstraintViolation<Service>> violations =
        validator.forExecutables().validateParameters(new Service(), method, new Object[] {param});
    return new ConstraintViolationException(violations);
  }

  private DataFetcherExceptionHandlerParameters parameters(Throwable exception) {
    DataFetchingEnvironment env =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .executionStepInfo(
                ExecutionStepInfo.newExecutionStepInfo()
                    .type(Scalars.GraphQLString)
                    .path(ResultPath.rootPath().segment("login"))
                    .build())
            .mergedField(MergedField.newMergedField(Field.newField("login").build()).build())
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(env)
        .exception(exception)
        .build();
  }

  public static class Param {
    @Email(message = "should be an email")
    private final String email;

    @NotBlank(message = "can't be empty")
    private final String username;

    public Param(String email, String username) {
      this.email = email;
      this.username = username;
    }
  }

  public static class Service {
    public void create(@Valid Param param) {}
  }
}
