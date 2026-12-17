package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.netflix.graphql.dgs.DgsQueryExecutor;
import graphql.ExecutionResult;
import graphql.GraphQLError;
import io.spring.application.ArticleQueryService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class GraphQLExceptionHandlingIntegrationTest {

  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @Autowired private TestRestTemplate restTemplate;

  @MockBean private UserRepository userRepository;

  @MockBean private ArticleQueryService articleQueryService;

  @AfterEach
  public void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_return_unauthenticated_error_for_invalid_login() {
    when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

    ExecutionResult result =
        dgsQueryExecutor.execute(
            "mutation { login(email: \"nobody@example.com\", password: \"wrong\") {"
                + " user { email } } }");

    assertEquals(1, result.getErrors().size());
    GraphQLError error = result.getErrors().get(0);
    assertEquals("invalid email or password", error.getMessage());
    assertEquals("UNAUTHENTICATED", error.getExtensions().get("errorType"));
  }

  @Test
  public void should_return_field_errors_for_invalid_create_user() {
    when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
    when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());

    ExecutionResult result =
        dgsQueryExecutor.execute(
            "mutation { createUser(input: {email: \"not-an-email\", username: \"\","
                + " password: \"123\"}) { ... on Error { errors { key value } } } }");

    assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().toString());
    DocumentContext data = JsonPath.parse((Object) result.getData());
    assertEquals(
        List.of("should be an email"),
        data.read("$.createUser.errors[?(@.key == 'email')].value[0]", List.class));
    assertEquals(
        List.of("can't be empty"),
        data.read("$.createUser.errors[?(@.key == 'username')].value[0]", List.class));
  }

  @Test
  public void should_return_bad_request_field_errors_for_invalid_create_article() {
    User user = new User("john@jacob.com", "johnjacob", "123", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, Collections.emptyList()));

    ExecutionResult result =
        dgsQueryExecutor.execute(
            "mutation { createArticle(input: {title: \"\", description: \"desc\", body: \"\"})"
                + " { article { slug } } }");

    assertEquals(1, result.getErrors().size());
    Map<String, Object> extensions = result.getErrors().get(0).getExtensions();
    assertEquals("BAD_REQUEST", extensions.get("errorType"));
    assertEquals(List.of("can't be empty"), extensions.get("title"));
    assertEquals(List.of("can't be empty"), extensions.get("body"));
  }

  @Test
  public void should_allow_anonymous_http_login_mutation() {
    when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

    ResponseEntity<String> response =
        restTemplate.postForEntity(
            "/graphql",
            Map.of(
                "query",
                "mutation { login(email: \"nobody@example.com\", password: \"wrong\") {"
                    + " user { email } } }"),
            String.class);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    DocumentContext body = JsonPath.parse(response.getBody());
    assertEquals(1, body.read("$.errors.length()", Integer.class));
    assertEquals("invalid email or password", body.read("$.errors[0].message"));
    assertEquals("UNAUTHENTICATED", body.read("$.errors[0].extensions.errorType"));
  }
}
