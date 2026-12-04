package io.spring.api.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "server.address=127.0.0.1",
      "spring.datasource.url=jdbc:sqlite:build/web-security-test.db"
    })
public class WebSecurityConfigIntegrationTest {
  @LocalServerPort private int port;

  @Test
  public void should_allow_anonymous_get_on_public_endpoints() {
    given().port(port).when().get("/tags").then().statusCode(200).body("tags", notNullValue());
  }

  @Test
  public void should_return_401_for_anonymous_feed_request() {
    given().port(port).when().get("/articles/feed").then().statusCode(401);
  }

  @Test
  public void should_return_401_for_anonymous_write_request() {
    given()
        .port(port)
        .contentType("application/json")
        .body("{\"article\": {\"title\": \"t\", \"description\": \"d\", \"body\": \"b\"}}")
        .when()
        .post("/articles")
        .then()
        .statusCode(401);
  }

  @Test
  public void should_keep_404_status_through_error_dispatch_for_anonymous_user() {
    given()
        .port(port)
        .when()
        .get("/articles/{slug}", "not-exists-" + UUID.randomUUID())
        .then()
        .statusCode(404);
  }

  @Test
  public void should_allow_cors_preflight_without_authentication() {
    given()
        .port(port)
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "Authorization, Content-Type")
        .when()
        .options("/articles")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", "*")
        .header("Access-Control-Allow-Methods", containsStringIgnoringCase("POST"))
        .header("Access-Control-Allow-Headers", containsStringIgnoringCase("Authorization"))
        .header("Access-Control-Allow-Headers", containsStringIgnoringCase("Content-Type"));
  }

  @Test
  public void should_accept_plain_graphql_request_body() {
    Map<String, Object> request = new HashMap<>();
    request.put("query", "{ tags }");

    given()
        .port(port)
        .contentType("application/json")
        .body(request)
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("data.tags", notNullValue())
        .body("errors", nullValue());
  }

  @Test
  public void should_return_unauthenticated_graphql_error_for_bad_login() {
    Map<String, Object> request = new HashMap<>();
    request.put(
        "query",
        "mutation { login(email: \"nobody@example.com\", password: \"wrong\") { user { email } } }");

    given()
        .port(port)
        .contentType("application/json")
        .body(request)
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("data.login", nullValue())
        .body("errors[0].message", equalTo("invalid email or password"))
        .body("errors[0].extensions.errorType", equalTo("UNAUTHENTICATED"));
  }
}
