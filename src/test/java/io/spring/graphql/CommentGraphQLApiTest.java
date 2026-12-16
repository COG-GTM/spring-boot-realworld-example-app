package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Covers CommentMutation (addComment/deleteComment) and CommentDatafetcher (CommentPayload.comment,
// Article.comments cursor paging) plus Comment.author resolution, per schema.graphqls.
public class CommentGraphQLApiTest extends GraphQLApiTestBase {
  // message of the first/last guard in ArticleDatafetcher (not an unboxing crash further down)
  private static final String PAGING_GUARD =
      "first \u548c last \u5fc5\u987b\u53ea\u5b58\u5728\u4e00\u4e2a";

  private static final String ADD =
      "mutation($s: String!, $b: String!) { addComment(slug: $s, body: $b) {"
          + " comment { id body createdAt updatedAt author { username } } } }";

  private static final String COMMENTS =
      "query($s: String!, $first: Int, $after: String, $last: Int, $before: String) {"
          + " article(slug: $s) { comments(first: $first, after: $after, last: $last,"
          + " before: $before) { edges { cursor node { id body author { username } } }"
          + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } } }";

  @Test
  public void add_comment_returns_comment_with_author() {
    TestUser author = register("poster");
    TestUser commenter = register("talker");
    String slug = createArticle(author.token, "Discuss " + UUID.randomUUID());

    JsonPath res = graphql(ADD, Map.of("s", slug, "b", "Nice post"), commenter.token);

    assertNull(res.get("errors"));
    assertEquals("Nice post", res.getString("data.addComment.comment.body"));
    assertEquals(commenter.username, res.getString("data.addComment.comment.author.username"));
    assertFalse(res.getString("data.addComment.comment.id").isEmpty());
    assertTrue(res.getString("data.addComment.comment.createdAt").endsWith("Z"));
  }

  @Test
  public void add_comment_requires_login() {
    TestUser author = register("poster");
    String slug = createArticle(author.token, "Quiet " + UUID.randomUUID());

    JsonPath res = graphql(ADD, Map.of("s", slug, "b", "anon"), null);

    assertFalse(res.getList("errors").isEmpty());
    JsonPath comments = graphql(COMMENTS, Map.of("s", slug, "first", 10), null);
    assertEquals(List.of(), comments.getList("data.article.comments.edges"));
  }

  @Test
  public void add_comment_to_unknown_article_returns_error() {
    TestUser commenter = register("talker");

    JsonPath res =
        graphql(ADD, Map.of("s", "missing-" + UUID.randomUUID(), "b", "hello"), commenter.token);

    assertNull(res.get("data.addComment"));
    assertFalse(res.getList("errors").isEmpty());
  }

  @Test
  public void article_comments_paginate_newest_first() throws InterruptedException {
    TestUser author = register("poster");
    String slug = createArticle(author.token, "Busy thread " + UUID.randomUUID());
    graphql(ADD, Map.of("s", slug, "b", "first"), author.token);
    Thread.sleep(20);
    graphql(ADD, Map.of("s", slug, "b", "second"), author.token);
    Thread.sleep(20);
    graphql(ADD, Map.of("s", slug, "b", "third"), author.token);

    JsonPath page1 = graphql(COMMENTS, Map.of("s", slug, "first", 2), null);
    assertEquals(
        List.of("third", "second"), page1.getList("data.article.comments.edges.node.body"));
    assertTrue(page1.getBoolean("data.article.comments.pageInfo.hasNextPage"));
    assertEquals(
        List.of(author.username, author.username),
        page1.getList("data.article.comments.edges.node.author.username"));

    String end = page1.getString("data.article.comments.pageInfo.endCursor");
    JsonPath page2 = graphql(COMMENTS, Map.of("s", slug, "first", 2, "after", end), null);
    assertEquals(List.of("first"), page2.getList("data.article.comments.edges.node.body"));
    assertFalse(page2.getBoolean("data.article.comments.pageInfo.hasNextPage"));

    String oldest = page2.getString("data.article.comments.pageInfo.startCursor");
    JsonPath back = graphql(COMMENTS, Map.of("s", slug, "last", 1, "before", oldest), null);
    assertEquals(List.of("second"), back.getList("data.article.comments.edges.node.body"));
    assertTrue(back.getBoolean("data.article.comments.pageInfo.hasPreviousPage"));
  }

  @Test
  public void article_comments_without_first_or_last_is_rejected() {
    TestUser author = register("poster");
    String slug = createArticle(author.token, "No paging " + UUID.randomUUID());

    JsonPath res =
        graphql(
            "query($s: String!) { article(slug: $s) { slug comments { edges { cursor } } } }",
            Map.of("s", slug),
            null);

    assertEquals(slug, res.getString("data.article.slug"));
    assertNull(res.get("data.article.comments"));
    assertTrue(res.getString("errors[0].message").contains(PAGING_GUARD));
  }

  @Test
  public void comment_author_can_delete_but_other_users_cannot() {
    TestUser author = register("poster");
    TestUser commenter = register("talker");
    TestUser stranger = register("stranger");
    String slug = createArticle(author.token, "Moderated " + UUID.randomUUID());
    String id =
        graphql(ADD, Map.of("s", slug, "b", "keep?"), commenter.token)
            .getString("data.addComment.comment.id");
    String delete =
        "mutation($s: String!, $id: ID!) { deleteComment(slug: $s, id: $id) { success } }";

    JsonPath denied = graphql(delete, Map.of("s", slug, "id", id), stranger.token);
    assertFalse(denied.getList("errors").isEmpty());
    assertEquals(
        List.of(id),
        graphql(COMMENTS, Map.of("s", slug, "first", 5), null)
            .getList("data.article.comments.edges.node.id"));

    JsonPath ok = graphql(delete, Map.of("s", slug, "id", id), commenter.token);
    assertTrue(ok.getBoolean("data.deleteComment.success"));
    assertEquals(
        List.of(),
        graphql(COMMENTS, Map.of("s", slug, "first", 5), null)
            .getList("data.article.comments.edges"));

    JsonPath again = graphql(delete, Map.of("s", slug, "id", id), commenter.token);
    assertFalse(again.getList("errors").isEmpty());
  }

  @Test
  public void article_author_can_delete_any_comment_on_their_article() {
    TestUser author = register("poster");
    TestUser commenter = register("talker");
    String slug = createArticle(author.token, "My house " + UUID.randomUUID());
    String id =
        graphql(ADD, Map.of("s", slug, "b", "spam"), commenter.token)
            .getString("data.addComment.comment.id");

    JsonPath ok =
        graphql(
            "mutation($s: String!, $id: ID!) { deleteComment(slug: $s, id: $id) { success } }",
            Map.of("s", slug, "id", id),
            author.token);

    assertTrue(ok.getBoolean("data.deleteComment.success"));
    assertEquals(
        List.of(),
        graphql(COMMENTS, Map.of("s", slug, "first", 5), null)
            .getList("data.article.comments.edges"));
  }
}
