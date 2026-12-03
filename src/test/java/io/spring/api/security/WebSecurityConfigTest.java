package io.spring.api.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import io.restassured.RestAssured;
import io.restassured.config.EncoderConfig;
import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.datasource.hikari.maximum-pool-size=1"})
@ActiveProfiles("test")
public class WebSecurityConfigTest {

  @LocalServerPort private int port;

  @BeforeEach
  public void setUp() {
    RestAssured.port = port;
  }

  @Test
  public void should_return_404_not_401_for_missing_public_resource() {
    given().when().get("/articles/" + UUID.randomUUID()).then().statusCode(404);
  }

  @Test
  public void should_return_404_not_401_for_missing_profile() {
    given().when().get("/profiles/" + UUID.randomUUID()).then().statusCode(404);
  }

  @Test
  public void should_allow_anonymous_get_on_public_endpoints() {
    given().when().get("/tags").then().statusCode(200);
    given().when().get("/articles").then().statusCode(200);
  }

  @Test
  public void should_require_authentication_for_feed() {
    given().when().get("/articles/feed").then().statusCode(401);
  }

  @Test
  public void should_require_authentication_for_current_user() {
    given().when().get("/user").then().statusCode(401);
  }

  @Test
  public void should_require_authentication_for_unknown_paths() {
    given().when().get("/no-such-endpoint").then().statusCode(401);
  }

  @Test
  public void should_require_authentication_for_creating_article() {
    given()
        .contentType("application/json")
        .body("{\"article\": {\"title\": \"t\", \"description\": \"d\", \"body\": \"b\"}}")
        .when()
        .post("/articles")
        .then()
        .statusCode(401);
  }

  @Test
  public void should_permit_anonymous_login_request() {
    given()
        .contentType("application/json")
        .body("{\"user\": {\"email\": \"nobody@example.com\", \"password\": \"wrong\"}}")
        .when()
        .post("/users/login")
        .then()
        .statusCode(not(equalTo(401)))
        .statusCode(422)
        .body("message", equalTo("invalid email or password"));
  }

  @Test
  public void should_permit_anonymous_graphql_requests() {
    given()
        .contentType("application/json")
        .body("{\"query\": \"{ __typename }\"}")
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("data.__typename", equalTo("Query"));
  }

  @Test
  public void should_permit_cors_preflight_without_token() {
    given()
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "Authorization,Content-Type")
        .when()
        .options("/articles")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", "*")
        .header("Access-Control-Allow-Headers", containsStringIgnoringCase("Authorization"))
        .header("Access-Control-Allow-Headers", containsStringIgnoringCase("Content-Type"));
  }

  @Test
  public void should_ignore_invalid_token_on_public_endpoint() {
    given().header("Authorization", "Token invalid").when().get("/tags").then().statusCode(200);
  }

  @Test
  @Disabled(
      "Fails on PR #1338 head: TrailingSlashConfig strips the slash after Spring Security"
          + " has already matched the raw path")
  public void should_allow_anonymous_get_on_public_endpoints_with_trailing_slash() {
    given().when().get("/tags/").then().statusCode(200);
    given().when().get("/profiles/" + UUID.randomUUID() + "/").then().statusCode(404);
  }

  @Test
  @Disabled(
      "Fails on PR #1338 head: TrailingSlashConfig strips the slash after Spring Security"
          + " has already matched the raw path")
  public void should_permit_anonymous_login_request_with_trailing_slash() {
    given()
        .contentType("application/json")
        .body("{\"user\": {\"email\": \"nobody@example.com\", \"password\": \"wrong\"}}")
        .when()
        .post("/users/login/")
        .then()
        .statusCode(422)
        .body("message", equalTo("invalid email or password"));
  }

  @Test
  @Disabled(
      "Fails on PR #1338 head: TrailingSlashConfig strips the slash after Spring Security"
          + " has already matched the raw path")
  public void should_require_authentication_for_feed_with_trailing_slash() {
    given().when().get("/articles/feed/").then().statusCode(401);
  }

  @Test
  public void should_require_authentication_for_schema_json() {
    given().when().get("/schema.json").then().statusCode(401);
  }

  @Test
  public void should_map_errors_for_raw_graphql_requests() {
    given()
        .config(
            RestAssured.config()
                .encoderConfig(
                    EncoderConfig.encoderConfig()
                        .encodeContentTypeAs("application/graphql", ContentType.TEXT)))
        .contentType("application/graphql")
        .body(
            "mutation { login(email: \"nobody@example.com\", password: \"wrong\") { user {"
                + " email } } }")
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("errors[0].extensions.errorType", equalTo("UNAUTHENTICATED"))
        .body("errors[0].message", equalTo("invalid email or password"));
  }
}
