package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// End-to-end GraphQL journey from the RealWorld spec: sign up -> log in -> create -> read -> update
// -> comment -> favorite -> delete, all through POST /graphql with the JWT from login.
public class GraphQLEndToEndFlowTest extends GraphQLApiTestBase {

  @Test
  public void sign_up_login_create_read_update_comment_favorite_delete() {
    String username = "e2e" + UUID.randomUUID().toString().substring(0, 8);
    String email = username + "@example.com";

    JsonPath signup =
        graphql(
            "mutation($i: CreateUserInput) { createUser(input: $i) { ... on UserPayload {"
                + " user { username } } } }",
            Map.of("i", Map.of("email", email, "username", username, "password", "s3cret-pw")),
            null);
    assertEquals(username, signup.getString("data.createUser.user.username"));

    JsonPath login =
        graphql(
            "mutation($e: String!, $p: String!) { login(email: $e, password: $p) { user { token } } }",
            Map.of("e", email, "p", "s3cret-pw"),
            null);
    String token = login.getString("data.login.user.token");
    assertEquals(
        username, graphql("{ me { username } }", null, token).getString("data.me.username"));

    String title = "End to end " + username;
    JsonPath created =
        graphql(
            "mutation($i: CreateArticleInput!) { createArticle(input: $i) { article { slug } } }",
            Map.of(
                "i",
                Map.of(
                    "title", title, "description", "e2e", "body", "v1", "tagList", List.of("e2e"))),
            token);
    String slug = created.getString("data.createArticle.article.slug");

    JsonPath read =
        graphql(
            "query($s: String!) { article(slug: $s) { title body tagList author { username } } }",
            Map.of("s", slug),
            null);
    assertEquals(title, read.getString("data.article.title"));
    assertEquals("v1", read.getString("data.article.body"));
    assertEquals(List.of("e2e"), read.getList("data.article.tagList"));
    assertEquals(username, read.getString("data.article.author.username"));

    JsonPath updated =
        graphql(
            "mutation($s: String!) { updateArticle(slug: $s, changes: { body: \"v2\" }) {"
                + " article { body } } }",
            Map.of("s", slug),
            token);
    assertEquals("v2", updated.getString("data.updateArticle.article.body"));

    graphql(
        "mutation($s: String!) { addComment(slug: $s, body: \"first!\") { comment { id } } }",
        Map.of("s", slug),
        token);
    graphql(
        "mutation($s: String!) { favoriteArticle(slug: $s) { article { slug } } }",
        Map.of("s", slug),
        token);

    JsonPath full =
        graphql(
            "query($s: String!) { article(slug: $s) { body favorited favoritesCount"
                + " comments(first: 10) { edges { node { body author { username } } } } } }",
            Map.of("s", slug),
            token);
    assertEquals("v2", full.getString("data.article.body"));
    assertTrue(full.getBoolean("data.article.favorited"));
    assertEquals(1, full.getInt("data.article.favoritesCount"));
    assertEquals(List.of("first!"), full.getList("data.article.comments.edges.node.body"));
    assertEquals(username, full.getString("data.article.comments.edges[0].node.author.username"));

    JsonPath deleted =
        graphql(
            "mutation($s: String!) { deleteArticle(slug: $s) { success } }",
            Map.of("s", slug),
            token);
    assertTrue(deleted.getBoolean("data.deleteArticle.success"));
    assertNull(
        graphql("query($s: String!) { article(slug: $s) { slug } }", Map.of("s", slug), null)
            .get("data.article"));
  }
}
