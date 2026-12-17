package io.spring.graphql.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.netflix.graphql.types.errors.ErrorType;
import graphql.GraphQLContext;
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
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private GraphQLCustomizeExceptionHandler handler;
  private Validator validator;

  static class SampleParam {
    @NotBlank(message = "can't be empty")
    @Email(message = "should be an email")
    private final String email;

    @NotBlank(message = "can't be empty")
    private final String username;

    SampleParam(String email, String username) {
      this.email = email;
      this.username = username;
    }
  }

  static class SampleService {
    public void create(@Valid SampleParam param) {}
  }

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
    validator = Validation.buildDefaultValidatorFactory().getValidator();
  }

  private DataFetcherExceptionHandlerParameters params(Throwable exception) {
    DataFetchingEnvironment env =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .executionStepInfo(
                ExecutionStepInfo.newExecutionStepInfo()
                    .type(Scalars.GraphQLString)
                    .path(ResultPath.parse("/login"))
                    .build())
            .mergedField(MergedField.newMergedField(Field.newField("login").build()).build())
            .graphQLContext(GraphQLContext.newContext().build())
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(env)
        .exception(exception)
        .build();
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(params(new InvalidAuthenticationException())).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertEquals("invalid email or password", error.getMessage());
    assertEquals(List.of("login"), error.getPath());
    assertEquals(ErrorType.UNAUTHENTICATED.name(), error.getExtensions().get("errorType"));
  }

  @Test
  public void should_map_constraint_violation_to_bad_request_with_field_errors() throws Exception {
    ConstraintViolationException cve =
        new ConstraintViolationException(validator.validate(new SampleParam("not-an-email", "")));

    DataFetcherExceptionHandlerResult result = handler.handleException(params(cve)).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    Map<String, Object> extensions = error.getExtensions();
    assertEquals(ErrorType.BAD_REQUEST.name(), extensions.get("errorType"));
    assertEquals(List.of("should be an email"), extensions.get("email"));
    assertEquals(List.of("can't be empty"), extensions.get("username"));
    assertEquals(List.of("login"), error.getPath());
  }

  @Test
  public void should_strip_method_and_parameter_prefix_from_method_validation_paths()
      throws Exception {
    SampleService service = new SampleService();
    ConstraintViolationException cve =
        new ConstraintViolationException(
            validator
                .forExecutables()
                .validateParameters(
                    service,
                    SampleService.class.getMethod("create", SampleParam.class),
                    new Object[] {new SampleParam("not-an-email", "")}));

    DataFetcherExceptionHandlerResult result = handler.handleException(params(cve)).get();

    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    assertEquals(List.of("should be an email"), extensions.get("email"));
    assertEquals(List.of("can't be empty"), extensions.get("username"));

    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);
    assertEquals(
        List.of("email", "username"),
        error.getErrors().stream().map(ErrorItem::getKey).sorted().collect(Collectors.toList()));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(params(new IllegalStateException("boom"))).get();

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertTrue(error.getMessage().contains("boom"));
    assertEquals(ErrorType.INTERNAL.name(), error.getExtensions().get("errorType"));
  }

  @Test
  public void should_convert_constraint_violation_to_error_data() {
    ConstraintViolationException cve =
        new ConstraintViolationException(validator.validate(new SampleParam("", "")));

    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);

    assertEquals("BAD_REQUEST", error.getMessage());
    Map<String, List<String>> byKey =
        error.getErrors().stream()
            .collect(Collectors.toMap(ErrorItem::getKey, ErrorItem::getValue));
    assertEquals(List.of("can't be empty"), byKey.get("username"));
    assertEquals(List.of("can't be empty"), byKey.get("email"));
  }
}
