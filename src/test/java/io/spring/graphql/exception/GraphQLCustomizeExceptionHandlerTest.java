package io.spring.graphql.exception;

import static org.assertj.core.api.Assertions.assertThat;

import graphql.GraphQLError;
import graphql.Scalars;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ExecutionStepInfo;
import graphql.execution.MergedField;
import graphql.execution.ResultPath;
import graphql.language.Field;
import graphql.language.SourceLocation;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingEnvironmentImpl;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.application.user.PasswordLengthConstraint;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private GraphQLCustomizeExceptionHandler handler;

  @BeforeEach
  public void setUp() {
    handler = new GraphQLCustomizeExceptionHandler();
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(new InvalidAuthenticationException())).get();

    assertThat(result.getErrors()).hasSize(1);
    GraphQLError error = result.getErrors().get(0);
    assertThat(error.getMessage()).isEqualTo("invalid email or password");
    assertThat(error.getPath()).containsExactly("login");
    assertThat(error.getExtensions()).containsEntry("errorType", "UNAUTHENTICATED");
  }

  @Test
  public void should_map_constraint_violations_to_bad_request_with_field_errors() throws Exception {
    ConstraintViolationException exception;
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      exception =
          new ConstraintViolationException(
              factory
                  .getValidator()
                  .forExecutables()
                  .validateParameters(
                      new Mutation(),
                      Mutation.class.getMethod("createUser", Input.class),
                      new Object[] {new Input("a".repeat(73))}));
    }

    DataFetcherExceptionHandlerResult result = handler.handleException(parameters(exception)).get();

    assertThat(result.getErrors()).hasSize(1);
    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    assertThat(extensions).containsEntry("errorType", "BAD_REQUEST");
    assertThat(extensions).containsEntry("password", List.of("is too long (maximum is 72 bytes)"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(new IllegalStateException("boom"))).get();

    assertThat(result.getErrors()).hasSize(1);
    assertThat(result.getErrors().get(0).getPath()).containsExactly("login");
    assertThat(result.getErrors().get(0).getExtensions()).containsEntry("errorType", "INTERNAL");
  }

  private DataFetcherExceptionHandlerParameters parameters(Throwable exception) {
    DataFetchingEnvironment environment =
        DataFetchingEnvironmentImpl.newDataFetchingEnvironment()
            .mergedField(
                MergedField.newMergedField(
                        Field.newField("login").sourceLocation(new SourceLocation(1, 1)).build())
                    .build())
            .executionStepInfo(
                ExecutionStepInfo.newExecutionStepInfo()
                    .type(Scalars.GraphQLString)
                    .path(ResultPath.rootPath().segment("login"))
                    .build())
            .build();
    return DataFetcherExceptionHandlerParameters.newExceptionParameters()
        .dataFetchingEnvironment(environment)
        .exception(exception)
        .build();
  }

  public static class Mutation {
    public void createUser(@Valid Input input) {}
  }

  public static class Input {
    @PasswordLengthConstraint private final String password;

    public Input(String password) {
      this.password = password;
    }
  }
}
