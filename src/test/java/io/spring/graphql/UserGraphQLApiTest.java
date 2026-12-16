package io.spring.graphql;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Covers UserMutation (createUser/login/updateUser) and MeDatafetcher (me, User.profile) over
// POST /graphql, per the UserResult/UserPayload/Error types in schema/schema.graphqls.
public class UserGraphQLApiTest extends GraphQLApiTestBase {

  private static final String CREATE_USER =
      "mutation($input: CreateUserInput) { createUser(input: $input) { __typename"
          + " ... on UserPayload { user { username email token profile { username following } } }"
          + " ... on Error { message errors { key value } } } }";

  @Test
  public void create_user_returns_user_payload_with_token_and_profile() {
    String username = "new" + UUID.randomUUID().toString().substring(0, 8);
    JsonPath res =
        graphql(
            CREATE_USER,
            Map.of(
                "input",
                Map.of("email", username + "@example.com", "username", username, "password", "pw")),
            null);

    assertEquals("UserPayload", res.getString("data.createUser.__typename"));
    assertEquals(username, res.getString("data.createUser.user.username"));
    assertEquals(username + "@example.com", res.getString("data.createUser.user.email"));
    assertFalse(res.getString("data.createUser.user.token").isEmpty());
    assertEquals(username, res.getString("data.createUser.user.profile.username"));
    assertFalse(res.getBoolean("data.createUser.user.profile.following"));
  }

  @Test
  public void create_user_with_taken_email_and_username_returns_error_union() {
    TestUser existing = register("taken");

    JsonPath res =
        graphql(
            CREATE_USER,
            Map.of(
                "input",
                Map.of("email", existing.email, "username", existing.username, "password", "pw")),
            null);

    assertNull(res.get("errors"));
    assertEquals("Error", res.getString("data.createUser.__typename"));
    assertEquals("BAD_REQUEST", res.getString("data.createUser.message"));
    List<Map<String, Object>> items = res.getList("data.createUser.errors");
    Map<Object, Object> byKey = new java.util.HashMap<>();
    items.forEach(i -> byKey.put(i.get("key"), i.get("value")));
    assertEquals(List.of("duplicated email"), byKey.get("email"));
    assertEquals(List.of("duplicated username"), byKey.get("username"));
  }

  @Test
  public void create_user_with_invalid_email_returns_validation_error() {
    JsonPath res =
        graphql(
            CREATE_USER,
            Map.of(
                "input",
                Map.of(
                    "email",
                    "not-an-email",
                    "username",
                    "u" + UUID.randomUUID(),
                    "password",
                    "pw")),
            null);

    assertEquals("Error", res.getString("data.createUser.__typename"));
    assertEquals("email", res.getString("data.createUser.errors[0].key"));
    assertEquals("should be an email", res.getString("data.createUser.errors[0].value[0]"));
  }

  @Test
  public void login_with_correct_password_returns_token() {
    TestUser user = register("login");

    JsonPath res =
        graphql(
            "mutation($e: String!, $p: String!) { login(email: $e, password: $p) {"
                + " user { username token } } }",
            Map.of("e", user.email, "p", "pass"),
            null);

    assertEquals(user.username, res.getString("data.login.user.username"));
    assertNotNull(res.getString("data.login.user.token"));
  }

  @Test
  public void login_with_wrong_password_is_unauthenticated() {
    TestUser user = register("login");

    JsonPath res =
        graphql(
            "mutation($e: String!, $p: String!) { login(email: $e, password: $p) { user { token } } }",
            Map.of("e", user.email, "p", "wrong"),
            null);

    assertNull(res.get("data.login"));
    assertEquals("invalid email or password", res.getString("errors[0].message"));
    assertEquals("UNAUTHENTICATED", res.getString("errors[0].extensions.errorType"));
    assertEquals(List.of("login"), res.getList("errors[0].path"));
  }

  @Test
  public void login_with_unknown_email_is_unauthenticated() {
    JsonPath res =
        graphql(
            "mutation { login(email: \"nobody-"
                + UUID.randomUUID()
                + "@example.com\","
                + " password: \"pass\") { user { token } } }",
            null,
            null);

    assertEquals("UNAUTHENTICATED", res.getString("errors[0].extensions.errorType"));
  }

  @Test
  public void me_returns_current_user_with_the_request_token() {
    TestUser user = register("me");

    JsonPath res =
        graphql("{ me { username email token profile { username } } }", null, user.token);

    assertEquals(user.username, res.getString("data.me.username"));
    assertEquals(user.email, res.getString("data.me.email"));
    assertEquals(user.token, res.getString("data.me.token"));
    assertEquals(user.username, res.getString("data.me.profile.username"));
  }

  @Test
  public void me_is_null_for_request_with_unauthenticated_authorization_header() {
    JsonPath res =
        given()
            .baseUri("http://127.0.0.1")
            .port(port)
            .contentType(ContentType.JSON)
            .header("Authorization", "")
            .body(Map.of("query", "{ me { username } }"))
            .post("/graphql")
            .then()
            .statusCode(200)
            .extract()
            .jsonPath();

    assertNull(res.get("errors"));
    assertNull(res.get("data.me"));
  }

  @Test
  public void update_user_changes_profile_fields_for_current_user() {
    TestUser user = register("upd");

    JsonPath res =
        graphql(
            "mutation($c: UpdateUserInput!) { updateUser(changes: $c) {"
                + " user { username email profile { bio image } } } }",
            Map.of("c", Map.of("bio", "I test GraphQL", "image", "https://example.com/me.png")),
            user.token);

    assertEquals(user.username, res.getString("data.updateUser.user.username"));
    assertEquals("I test GraphQL", res.getString("data.updateUser.user.profile.bio"));
    assertEquals("https://example.com/me.png", res.getString("data.updateUser.user.profile.image"));

    JsonPath profile =
        graphql(
            "query($u: String!) { profile(username: $u) { profile { bio } } }",
            Map.of("u", user.username),
            null);
    assertEquals("I test GraphQL", profile.getString("data.profile.profile.bio"));
  }

  @Test
  public void update_user_to_an_existing_email_is_a_bad_request() {
    TestUser user = register("upd");
    TestUser other = register("upd");

    JsonPath res =
        graphql(
            "mutation($c: UpdateUserInput!) { updateUser(changes: $c) { user { email } } }",
            Map.of("c", Map.of("email", other.email)),
            user.token);

    assertNull(res.get("data.updateUser"));
    assertEquals("BAD_REQUEST", res.getString("errors[0].extensions.errorType"));
    assertEquals(List.of("email already exist"), res.getList("errors[0].extensions.email"));
  }

  @Test
  public void update_user_without_login_returns_null_and_changes_nothing() {
    JsonPath res =
        graphql(
            "mutation { updateUser(changes: { bio: \"x\" }) { user { username } } }", null, null);

    assertNull(res.get("errors"));
    assertTrue(res.getMap("data").containsKey("updateUser"));
    assertNull(res.get("data.updateUser"));
  }
}
