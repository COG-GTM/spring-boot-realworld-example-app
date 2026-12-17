package io.spring.graphql.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import graphql.GraphQLError;
import graphql.Scalars;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.ExecutionStepInfo;
import graphql.execution.MergedField;
import graphql.execution.ResultPath;
import graphql.language.Field;
import graphql.schema.DataFetchingEnvironmentImpl;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.graphql.types.Error;
import io.spring.graphql.types.ErrorItem;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.Valid;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import org.junit.jupiter.api.Test;

// Covers GraphQLCustomizeExceptionHandler: auth failures -> UNAUTHENTICATED, bean-validation
// failures -> BAD_REQUEST with per-field messages, everything else -> DGS default handler; and
// getErrorsAsData, which builds the schema's `Error { message errors { key value } }` type.
public class GraphQLCustomizeExceptionHandlerTest {

  private final GraphQLCustomizeExceptionHandler handler = new GraphQLCustomizeExceptionHandler();
  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

  static class SignupForm {
    @NotBlank(message = "can't be empty")
    @Email(message = "should be an email")
    String email;

    @NotBlank(message = "can't be empty")
    @Size(min = 3, message = "is too short")
    String username;

    SignupForm(String email, String username) {
      this.email = email;
      this.username = username;
    }
  }

  static class SignupService {
    public void createUser(@Valid SignupForm form) {}
  }

  private static DataFetcherExceptionHandlerParameters params(Throwable exception) {
    ExecutionStepInfo stepInfo =
        ExecutionStepInfo.newExecutionStepInfo()
            .type(Scalars.GraphQLString)
            .path(ResultPath.parse("/createUser"))
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .exception(exception)
        .dataFetchingEnvironment(
            DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
                .executionStepInfo(stepInfo)
                .mergedField(MergedField.newMergedField(new Field("createUser")).build())
                .build())
        .build();
  }

  private ConstraintViolationException methodViolations(SignupForm form) throws Exception {
    Method method = SignupService.class.getMethod("createUser", SignupForm.class);
    Set<ConstraintViolation<SignupService>> violations =
        validator
            .forExecutables()
            .validateParameters(new SignupService(), method, new Object[] {form});
    return new ConstraintViolationException(violations);
  }

  @Test
  public void invalid_authentication_maps_to_unauthenticated_error() {
    List<GraphQLError> errors =
        handler.onException(params(new InvalidAuthenticationException())).getErrors();

    assertEquals(1, errors.size());
    GraphQLError error = errors.get(0);
    assertEquals("invalid email or password", error.getMessage());
    assertEquals(List.of("createUser"), error.getPath());
    assertEquals("UNAUTHENTICATED", error.getExtensions().get("errorType"));
  }

  @Test
  public void constraint_violation_maps_to_bad_request_with_field_messages() throws Exception {
    ConstraintViolationException cve = methodViolations(new SignupForm("not-an-email", ""));

    List<GraphQLError> errors = handler.onException(params(cve)).getErrors();

    assertEquals(1, errors.size());
    Map<String, Object> extensions = errors.get(0).getExtensions();
    // method parameter path "createUser.form.email" is reported as the bare field "email"
    assertEquals(List.of("should be an email"), extensions.get("email"));
    assertEquals(
        Set.of("can't be empty", "is too short"), Set.copyOf((List<?>) extensions.get("username")));
    assertEquals(List.of("createUser"), errors.get(0).getPath());
  }

  @Test
  public void other_exceptions_fall_back_to_default_dgs_handler() {
    List<GraphQLError> errors =
        handler.onException(params(new IllegalStateException("boom"))).getErrors();

    assertEquals(1, errors.size());
    assertEquals("INTERNAL", errors.get(0).getExtensions().get("errorType"));
    assertEquals(List.of("createUser"), errors.get(0).getPath());
  }

  @Test
  public void errors_as_data_groups_messages_by_field() throws Exception {
    Error error =
        GraphQLCustomizeExceptionHandler.getErrorsAsData(methodViolations(new SignupForm("", "")));

    assertEquals("BAD_REQUEST", error.getMessage());
    Map<String, List<String>> byKey =
        error.getErrors().stream()
            .collect(Collectors.toMap(ErrorItem::getKey, ErrorItem::getValue));
    assertEquals(Set.of("email", "username"), byKey.keySet());
    assertEquals(Set.of("can't be empty", "is too short"), Set.copyOf(byKey.get("username")));
    assertEquals(List.of("can't be empty"), byKey.get("email"));
  }

  @Test
  public void errors_as_data_keeps_single_segment_property_paths() {
    // bean (not method) validation yields a one-segment path such as "email"
    ConstraintViolationException cve =
        new ConstraintViolationException(validator.validate(new SignupForm("bad", "bob")));

    Error error = GraphQLCustomizeExceptionHandler.getErrorsAsData(cve);

    assertEquals(1, error.getErrors().size());
    assertEquals("email", error.getErrors().get(0).getKey());
    assertEquals(List.of("should be an email"), error.getErrors().get(0).getValue());
  }
}
