package io.spring.api.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class WebSecurityConfigIntegrationTest {

  @LocalServerPort private int port;

  private String suffix;

  @BeforeEach
  public void setUp() {
    RestAssured.port = port;
    suffix = UUID.randomUUID().toString().substring(0, 8);
  }

  private String registerAndGetToken() {
    return given()
        .contentType(ContentType.JSON)
        .body(
            Map.of(
                "user",
                Map.of(
                    "email",
                    "sec-" + suffix + "@example.com",
                    "username",
                    "sec-" + suffix,
                    "password",
                    "secret")))
        .when()
        .post("/users")
        .then()
        .statusCode(201)
        .extract()
        .path("user.token");
  }

  @Test
  public void should_return_404_for_missing_profile_without_auth() {
    given().when().get("/profiles/missing-" + suffix).then().statusCode(404);
  }

  @Test
  public void should_return_404_for_missing_article_without_auth() {
    given().when().get("/articles/missing-" + suffix).then().statusCode(404);
  }

  @Test
  public void should_return_404_for_missing_article_with_auth() {
    String token = registerAndGetToken();

    given()
        .header("Authorization", "Token " + token)
        .when()
        .delete("/articles/missing-" + suffix)
        .then()
        .statusCode(404);
  }

  @Test
  public void should_return_401_for_protected_endpoint_without_auth() {
    given().when().get("/user").then().statusCode(401);
  }

  @Test
  public void should_return_401_for_invalid_token() {
    given().header("Authorization", "Token invalid").when().get("/user").then().statusCode(401);
  }

  @Test
  public void should_authenticate_with_token_from_registration() {
    String token = registerAndGetToken();

    given()
        .header("Authorization", "Token " + token)
        .when()
        .get("/user")
        .then()
        .statusCode(200)
        .body("user.username", equalTo("sec-" + suffix));
  }

  @Test
  public void should_allow_cors_preflight() {
    given()
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "Authorization,Content-Type")
        .when()
        .options("/articles")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", "*");
  }

  @Test
  public void should_permit_graphql_without_auth() {
    given()
        .contentType(ContentType.JSON)
        .body(Map.of("query", "{ tags }"))
        .when()
        .post("/graphql")
        .then()
        .statusCode(200);
  }
}
