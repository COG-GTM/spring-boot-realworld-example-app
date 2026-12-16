package io.spring.api.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.service.DefaultJwtService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.LocalServerPort;

// Covers WebSecurityConfig access rules, 401 entry point, CORS and stateless sessions plus
// JwtTokenFilter wiring, over real HTTP with the full app context (README "Security").
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "spring.datasource.url=jdbc:sqlite:file:user-auth-it?mode=memory&cache=shared")
public class SecurityConfigIntegrationTest {
  @LocalServerPort private int port;
  @Autowired private JwtService jwtService;
  @Autowired private UserRepository userRepository;

  @Value("${jwt.secret}")
  private String jwtSecret;

  private String token;
  private String username;

  @BeforeEach
  public void setUp() {
    RestAssured.port = port;
    username = "sec" + UUID.randomUUID().toString().substring(0, 8);
    token =
        given()
            .contentType(ContentType.JSON)
            .body(
                "{\"user\":{\"email\":\""
                    + username
                    + "@example.com\",\"username\":\""
                    + username
                    + "\",\"password\":\"secret-pass\"}}")
            .post("/users")
            .then()
            .statusCode(201)
            .extract()
            .path("user.token");
  }

  @Test
  public void public_read_endpoints_need_no_token() {
    given().get("/tags").then().statusCode(200);
    given().get("/articles").then().statusCode(200);
    given().get("/profiles/" + username).then().statusCode(200);
    given().get("/profiles/nobody-" + UUID.randomUUID()).then().statusCode(404);
  }

  @Test
  public void graphql_endpoint_is_reachable_without_token() {
    given()
        .contentType(ContentType.JSON)
        .body("{\"query\":\"{ tags }\"}")
        .post("/graphql")
        .then()
        .statusCode(200)
        .body("errors", nullValue())
        .body("data.tags", notNullValue());
  }

  @Test
  public void protected_endpoints_return_401_without_token() {
    given().get("/user").then().statusCode(401);
    given().get("/articles/feed").then().statusCode(401);
    given()
        .contentType(ContentType.JSON)
        .body("{\"article\":{\"title\":\"t\",\"description\":\"d\",\"body\":\"b\"}}")
        .post("/articles")
        .then()
        .statusCode(401);
    given().post("/profiles/" + username + "/follow").then().statusCode(401);
  }

  @Test
  public void valid_token_opens_protected_endpoints() {
    given()
        .header("Authorization", "Token " + token)
        .get("/user")
        .then()
        .statusCode(200)
        .body("user.username", equalTo(username));
    given().header("Authorization", "Token " + token).get("/articles/feed").then().statusCode(200);
  }

  @Test
  public void malformed_forged_or_expired_tokens_get_401() {
    User registered = userRepository.findByUsername(username).get();
    String forged = new DefaultJwtService(jwtSecret + "-wrong-key", 3600).toToken(registered);
    String expired = new DefaultJwtService(jwtSecret, -60).toToken(registered);
    String unknownUser = jwtService.toToken(new User("fake@example.com", "fake", "x", "", ""));

    given().header("Authorization", "Token").get("/user").then().statusCode(401);
    given().header("Authorization", "Token not-a-jwt").get("/user").then().statusCode(401);
    given().header("Authorization", "Token " + forged).get("/user").then().statusCode(401);
    given().header("Authorization", "Token " + expired).get("/user").then().statusCode(401);
    given().header("Authorization", "Token " + unknownUser).get("/user").then().statusCode(401);
  }

  @Test
  public void cors_preflight_allows_any_origin_for_configured_methods_and_headers() {
    given()
        .header("Origin", "http://frontend.example")
        .header("Access-Control-Request-Method", "PUT")
        .header("Access-Control-Request-Headers", "Authorization, Content-Type")
        .options("/user")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", "*")
        .header("Access-Control-Allow-Methods", containsString("PUT"))
        .header("Access-Control-Allow-Headers", containsString("Authorization"))
        .header("Access-Control-Allow-Headers", containsString("Content-Type"));
  }

  @Test
  public void cors_preflight_rejects_unlisted_method() {
    given()
        .header("Origin", "http://frontend.example")
        .header("Access-Control-Request-Method", "TRACE")
        .options("/user")
        .then()
        .statusCode(403);
  }

  @Test
  public void api_is_stateless_and_sets_no_session_cookie() {
    given()
        .contentType(ContentType.JSON)
        .body(
            "{\"user\":{\"email\":\"" + username + "@example.com\",\"password\":\"secret-pass\"}}")
        .post("/users/login")
        .then()
        .statusCode(200)
        .header("Set-Cookie", nullValue());
    given()
        .header("Authorization", "Token " + token)
        .get("/user")
        .then()
        .statusCode(200)
        .header("Set-Cookie", nullValue());
  }
}
