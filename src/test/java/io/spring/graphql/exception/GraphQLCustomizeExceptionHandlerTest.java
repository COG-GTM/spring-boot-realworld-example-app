package io.spring.graphql.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import graphql.GraphQLError;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ResultPath;
import graphql.language.SourceLocation;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.application.user.UpdateUserParam;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.Test;

public class GraphQLCustomizeExceptionHandlerTest {

  private final GraphQLCustomizeExceptionHandler handler = new GraphQLCustomizeExceptionHandler();

  private DataFetcherExceptionHandlerParameters parameters(Throwable exception) {
    DataFetcherExceptionHandlerParameters parameters =
        mock(DataFetcherExceptionHandlerParameters.class);
    when(parameters.getException()).thenReturn(exception);
    when(parameters.getPath()).thenReturn(ResultPath.parse("/login"));
    when(parameters.getSourceLocation()).thenReturn(new SourceLocation(1, 1));
    return parameters;
  }

  @Test
  public void should_map_invalid_authentication_to_unauthenticated_error() {
    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(new InvalidAuthenticationException())).join();

    assertThat(result.getErrors()).hasSize(1);
    GraphQLError error = result.getErrors().get(0);
    assertThat(error.getMessage()).isEqualTo("invalid email or password");
    assertThat(error.getExtensions()).containsEntry("errorType", "UNAUTHENTICATED");
    assertThat(error.getPath()).containsExactly("login");
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() {
    RuntimeException exception = new IllegalStateException("boom");

    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(exception)).join();

    assertThat(result.getErrors()).hasSize(1);
    GraphQLError error = result.getErrors().get(0);
    assertThat(error.getMessage()).contains("boom");
    assertThat(error.getExtensions()).containsEntry("errorType", "INTERNAL");
    assertThat(error.getPath()).containsExactly("login");
  }

  @Test
  public void should_map_constraint_violations_to_bad_request_field_errors() {
    ConstraintViolationException exception;
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      exception =
          new ConstraintViolationException(
              factory
                  .getValidator()
                  .validate(UpdateUserParam.builder().email("not-an-email").build()));
    }

    DataFetcherExceptionHandlerResult result =
        handler.handleException(parameters(exception)).join();

    assertThat(result.getErrors()).hasSize(1);
    GraphQLError error = result.getErrors().get(0);
    assertThat(error.getExtensions())
        .containsEntry("errorType", "BAD_REQUEST")
        .containsEntry("email", List.of("should be an email"));
    assertThat(error.getPath()).containsExactly("login");
  }
}
