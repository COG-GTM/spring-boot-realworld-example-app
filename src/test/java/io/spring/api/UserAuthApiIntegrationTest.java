package io.spring.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.spring.core.service.JwtService;
import io.spring.core.user.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.LocalServerPort;

// Covers RealWorld "Registration", "Authentication", "Get/Update Current User" and the 422 error
// formats from CustomizeExceptionHandler, over real HTTP with real UserService and SQLite.
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "spring.datasource.url=jdbc:sqlite:file:user-auth-it?mode=memory&cache=shared")
public class UserAuthApiIntegrationTest {
  @LocalServerPort private int port;
  @Autowired private JwtService jwtService;
  @Autowired private UserRepository userRepository;

  @Value("${image.default}")
  private String defaultImage;

  private String username;
  private String email;

  @BeforeEach
  public void setUp() {
    RestAssured.port = port;
    username = "api" + UUID.randomUUID().toString().substring(0, 8);
    email = username + "@example.com";
  }

  private String registerBody(String email, String username, String password) {
    return String.format(
        "{\"user\":{\"email\":\"%s\",\"username\":\"%s\",\"password\":\"%s\"}}",
        email, username, password);
  }

  private String register(String email, String username) {
    return given()
        .contentType(ContentType.JSON)
        .body(registerBody(email, username, "secret-pass"))
        .post("/users")
        .then()
        .statusCode(201)
        .extract()
        .path("user.token");
  }

  @Test
  public void register_returns_201_with_user_and_token_for_the_new_user() {
    String token =
        given()
            .contentType(ContentType.JSON)
            .body(registerBody(email, username, "secret-pass"))
            .post("/users")
            .then()
            .statusCode(201)
            .body("user.email", equalTo(email))
            .body("user.username", equalTo(username))
            .body("user.bio", equalTo(""))
            .body("user.image", equalTo(defaultImage))
            .extract()
            .path("user.token");

    String storedId = userRepository.findByUsername(username).get().getId();
    assertEquals(storedId, jwtService.getSubFromToken(token).get());
  }

  @Test
  public void register_rejects_duplicated_email_and_username_with_422() {
    register(email, username);

    given()
        .contentType(ContentType.JSON)
        .body(registerBody(email, username, "other-pass"))
        .post("/users")
        .then()
        .statusCode(422)
        .body("errors.email", hasItem("duplicated email"))
        .body("errors.username", hasItem("duplicated username"));
  }

  @Test
  public void register_rejects_blank_fields_with_422() {
    given()
        .contentType(ContentType.JSON)
        .body(registerBody("", "", ""))
        .post("/users")
        .then()
        .statusCode(422)
        .body("errors.email", hasItem("can't be empty"))
        .body("errors.username", hasItem("can't be empty"))
        .body("errors.password", hasItem("can't be empty"));
  }

  @Test
  public void login_returns_user_and_working_token() {
    register(email, username);

    String token =
        given()
            .contentType(ContentType.JSON)
            .body("{\"user\":{\"email\":\"" + email + "\",\"password\":\"secret-pass\"}}")
            .post("/users/login")
            .then()
            .statusCode(200)
            .body("user.email", equalTo(email))
            .body("user.username", equalTo(username))
            .extract()
            .path("user.token");

    given()
        .header("Authorization", "Token " + token)
        .get("/user")
        .then()
        .statusCode(200)
        .body("user.email", equalTo(email))
        .body("user.token", equalTo(token));
  }

  @Test
  public void login_with_wrong_password_or_unknown_email_returns_422_message() {
    register(email, username);

    given()
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"email\":\"" + email + "\",\"password\":\"wrong-pass\"}}")
        .post("/users/login")
        .then()
        .statusCode(422)
        .body("message", equalTo("invalid email or password"));
    given()
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"email\":\"nobody-" + email + "\",\"password\":\"secret-pass\"}}")
        .post("/users/login")
        .then()
        .statusCode(422)
        .body("message", equalTo("invalid email or password"));
  }

  @Test
  public void login_validates_email_and_password_fields() {
    given()
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"email\":\"not-an-email\",\"password\":\"\"}}")
        .post("/users/login")
        .then()
        .statusCode(422)
        .body("errors.email", hasItem("should be an email"))
        .body("errors.password", hasItem("can't be empty"));
  }

  @Test
  public void update_current_user_changes_profile_fields() {
    String token = register(email, username);

    given()
        .header("Authorization", "Token " + token)
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"bio\":\"hello\",\"image\":\"https://example.com/me.png\"}}")
        .put("/user")
        .then()
        .statusCode(200)
        .body("user.email", equalTo(email))
        .body("user.username", equalTo(username))
        .body("user.bio", equalTo("hello"))
        .body("user.image", equalTo("https://example.com/me.png"))
        .body("user.token", equalTo(token));
  }

  @Test
  public void update_current_user_rejects_malformed_email_with_422() {
    String token = register(email, username);

    given()
        .header("Authorization", "Token " + token)
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"email\":\"bad-email\"}}")
        .put("/user")
        .then()
        .statusCode(422)
        .body("errors.email", hasItem("should be an email"));
  }

  @Test
  public void update_current_user_rejects_email_and_username_of_another_user_with_422() {
    String otherName = "other" + UUID.randomUUID().toString().substring(0, 8);
    register(otherName + "@example.com", otherName);
    String token = register(email, username);

    given()
        .header("Authorization", "Token " + token)
        .contentType(ContentType.JSON)
        .body(
            "{\"user\":{\"email\":\""
                + otherName
                + "@example.com\",\"username\":\""
                + otherName
                + "\"}}")
        .put("/user")
        .then()
        .statusCode(422)
        .body("errors.email", hasItem("email already exist"))
        .body("errors.username", hasItem("username already exist"));
  }
}
