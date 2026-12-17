package io.spring.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.LocalServerPort;

// End-to-end RealWorld user journey: sign up -> log in -> read/update profile -> create, read,
// update, delete an article, with another user's token refused (403, NoAuthorizationException).
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "spring.datasource.url=jdbc:sqlite:file:user-auth-it?mode=memory&cache=shared")
public class UserAuthEndToEndTest {
  @LocalServerPort private int port;

  @Test
  public void sign_up_log_in_update_profile_and_manage_own_article() {
    RestAssured.port = port;
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String email = "e2e" + suffix + "@example.com";
    String username = "e2e" + suffix;
    String renamed = "e2e-renamed" + suffix;

    // 1. sign up
    given()
        .contentType(ContentType.JSON)
        .body(
            "{\"user\":{\"email\":\""
                + email
                + "\",\"username\":\""
                + username
                + "\",\"password\":\"secret-pass\"}}")
        .post("/users")
        .then()
        .statusCode(201);

    // 2. log in
    String token =
        given()
            .contentType(ContentType.JSON)
            .body("{\"user\":{\"email\":\"" + email + "\",\"password\":\"secret-pass\"}}")
            .post("/users/login")
            .then()
            .statusCode(200)
            .extract()
            .path("user.token");
    String auth = "Token " + token;

    // 3. read and update the current user
    given()
        .header("Authorization", auth)
        .get("/user")
        .then()
        .body("user.username", equalTo(username));
    given()
        .header("Authorization", auth)
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"username\":\"" + renamed + "\",\"bio\":\"writer\"}}")
        .put("/user")
        .then()
        .statusCode(200)
        .body("user.username", equalTo(renamed));
    given()
        .header("Authorization", auth)
        .get("/user")
        .then()
        .body("user.username", equalTo(renamed))
        .body("user.bio", equalTo("writer"));
    given()
        .get("/profiles/" + renamed)
        .then()
        .statusCode(200)
        .body("profile.bio", equalTo("writer"));

    // 4. old credentials still log in after the profile change
    given()
        .contentType(ContentType.JSON)
        .body("{\"user\":{\"email\":\"" + email + "\",\"password\":\"secret-pass\"}}")
        .post("/users/login")
        .then()
        .statusCode(200)
        .body("user.username", equalTo(renamed));

    // 5. create, read and update an article as that user
    String slug =
        given()
            .header("Authorization", auth)
            .contentType(ContentType.JSON)
            .body(
                "{\"article\":{\"title\":\"E2E auth "
                    + suffix
                    + "\",\"description\":\"d\",\"body\":\"b\",\"tagList\":[\"e2e\"]}}")
            .post("/articles")
            .then()
            .statusCode(200)
            .body("article.author.username", equalTo(renamed))
            .extract()
            .path("article.slug");
    given().get("/articles/" + slug).then().statusCode(200).body("article.body", equalTo("b"));
    given()
        .header("Authorization", auth)
        .contentType(ContentType.JSON)
        .body("{\"article\":{\"body\":\"updated body\"}}")
        .put("/articles/" + slug)
        .then()
        .statusCode(200)
        .body("article.body", equalTo("updated body"));

    // 6. another signed-in user cannot change or delete it
    String intruderToken =
        given()
            .contentType(ContentType.JSON)
            .body(
                "{\"user\":{\"email\":\"intruder"
                    + suffix
                    + "@example.com\",\"username\":\"intruder"
                    + suffix
                    + "\",\"password\":\"secret-pass\"}}")
            .post("/users")
            .then()
            .statusCode(201)
            .extract()
            .path("user.token");
    given()
        .header("Authorization", "Token " + intruderToken)
        .contentType(ContentType.JSON)
        .body("{\"article\":{\"body\":\"hijacked\"}}")
        .put("/articles/" + slug)
        .then()
        .statusCode(403);
    given()
        .header("Authorization", "Token " + intruderToken)
        .delete("/articles/" + slug)
        .then()
        .statusCode(403);
    given()
        .get("/articles/" + slug)
        .then()
        .statusCode(200)
        .body("article.body", equalTo("updated body"));

    // 7. the author deletes it
    given().header("Authorization", auth).delete("/articles/" + slug).then().statusCode(204);
    given().get("/articles/" + slug).then().statusCode(404);
  }
}
