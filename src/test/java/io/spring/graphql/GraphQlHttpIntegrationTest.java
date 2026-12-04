package io.spring.graphql;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import io.restassured.RestAssured;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class GraphQlHttpIntegrationTest {

  @LocalServerPort private int port;

  @BeforeEach
  public void setUp() {
    RestAssured.port = port;
  }

  @Test
  public void should_accept_unwrapped_graphql_body_and_wrapped_rest_body() {
    String token =
        given()
            .contentType("application/json")
            .body(
                Map.of(
                    "user",
                    Map.of("email", "gql@test.io", "username", "gqluser", "password", "pass1234")))
            .when()
            .post("/users")
            .then()
            .statusCode(201)
            .extract()
            .path("user.token");

    given()
        .contentType("application/json")
        .header("Authorization", "Token " + token)
        .body(Map.of("query", "{ me { username email } tags }"))
        .when()
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("errors", equalTo(null))
        .body("data.me.username", equalTo("gqluser"))
        .body("data.tags", notNullValue());
  }
}
