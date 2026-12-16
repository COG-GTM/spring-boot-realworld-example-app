package io.spring.graphql;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Shared harness: full app context on a random port, real JWT filter and DGS /graphql endpoint,
// backed by a throwaway SQLite file migrated by Flyway.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
abstract class GraphQLApiTestBase {

  private static final String DB_FILE = "build/graphql-api-test-" + UUID.randomUUID() + ".db";

  @LocalServerPort protected int port;

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + DB_FILE);
  }

  protected JsonPath graphql(String query, Map<String, Object> variables, String token) {
    Map<String, Object> body = new HashMap<>();
    body.put("query", query);
    body.put("variables", variables == null ? new HashMap<>() : variables);
    return given()
        .port(port)
        .contentType(ContentType.JSON)
        .header("Authorization", token == null ? "" : "Token " + token)
        .body(body)
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath();
  }

  static class TestUser {
    final String username;
    final String email;
    final String token;

    TestUser(String username, String email, String token) {
      this.username = username;
      this.email = email;
      this.token = token;
    }
  }

  /** Registers a uniquely named user through the createUser mutation. */
  protected TestUser register(String prefix) {
    String username = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    JsonPath res =
        graphql(
            "mutation($input: CreateUserInput) { createUser(input: $input) {"
                + " ... on UserPayload { user { token } } } }",
            Map.of(
                "input",
                Map.of(
                    "email", username + "@example.com", "username", username, "password", "pass")),
            null);
    return new TestUser(
        username, username + "@example.com", res.getString("data.createUser.user.token"));
  }

  /** Creates an article through the createArticle mutation and returns its slug. */
  protected String createArticle(String token, String title, String... tags) {
    JsonPath res =
        graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { slug } } }",
            Map.of(
                "input",
                Map.of(
                    "title",
                    title,
                    "description",
                    "desc of " + title,
                    "body",
                    "body of " + title,
                    "tagList",
                    java.util.Arrays.asList(tags))),
            token);
    return res.getString("data.createArticle.article.slug");
  }
}
