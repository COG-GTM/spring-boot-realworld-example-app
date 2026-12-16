package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.path.json.JsonPath;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Covers ArticleMutation (create/update/favorite/unfavorite/delete) and ArticleDatafetcher
// (article, articles with filters + cursor paging, feed, tags) per schema/schema.graphqls.
public class ArticleGraphQLApiTest extends GraphQLApiTestBase {
  // message of the first/last guard in ArticleDatafetcher (not an unboxing crash further down)
  private static final String PAGING_GUARD =
      "first \u548c last \u5fc5\u987b\u53ea\u5b58\u5728\u4e00\u4e2a";

  private static final String ARTICLE_FIELDS =
      "slug title description body tagList favorited favoritesCount createdAt updatedAt"
          + " author { username following }";

  private static final String ARTICLES_PAGE =
      "query($first: Int, $after: String, $last: Int, $before: String, $author: String,"
          + " $tag: String, $fav: String) { articles(first: $first, after: $after, last: $last,"
          + " before: $before, authoredBy: $author, withTag: $tag, favoritedBy: $fav) {"
          + " edges { cursor node { slug } }"
          + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } }";

  @Test
  public void create_article_returns_article_with_author_and_tags() {
    TestUser author = register("writer");
    String title = "How to test " + UUID.randomUUID();

    JsonPath res =
        graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { "
                + ARTICLE_FIELDS
                + " } } }",
            Map.of(
                "input",
                Map.of(
                    "title",
                    title,
                    "description",
                    "a description",
                    "body",
                    "a body",
                    "tagList",
                    List.of("java", "graphql"))),
            author.token);

    assertNull(res.get("errors"));
    assertEquals(title, res.getString("data.createArticle.article.title"));
    assertEquals(
        title.toLowerCase().replace(' ', '-'), res.getString("data.createArticle.article.slug"));
    assertEquals("a description", res.getString("data.createArticle.article.description"));
    assertEquals("a body", res.getString("data.createArticle.article.body"));
    assertEquals(
        Set.of("java", "graphql"),
        new HashSet<>(res.getList("data.createArticle.article.tagList")));
    assertFalse(res.getBoolean("data.createArticle.article.favorited"));
    assertEquals(0, res.getInt("data.createArticle.article.favoritesCount"));
    assertEquals(author.username, res.getString("data.createArticle.article.author.username"));
    assertTrue(res.getString("data.createArticle.article.createdAt").endsWith("Z"));
  }

  @Test
  public void create_article_without_tags_has_empty_tag_list() {
    TestUser author = register("writer");

    JsonPath res =
        graphql(
            "mutation { createArticle(input: { title: \"untagged "
                + UUID.randomUUID()
                + "\","
                + " description: \"d\", body: \"b\" }) { article { tagList } } }",
            null,
            author.token);

    assertEquals(List.of(), res.getList("data.createArticle.article.tagList"));
  }

  @Test
  public void create_article_requires_login() {
    String title = "anon " + UUID.randomUUID();
    JsonPath res =
        graphql(
            "mutation { createArticle(input: { title: \""
                + title
                + "\", description: \"d\","
                + " body: \"b\" }) { article { slug } } }",
            null,
            null);

    assertNull(res.get("data.createArticle"));
    assertFalse(res.getList("errors").isEmpty());
    JsonPath lookup =
        graphql("{ article(slug: \"" + title.replace(' ', '-') + "\") { slug } }", null, null);
    assertNull(lookup.get("data.article"));
  }

  @Test
  public void create_article_with_duplicate_title_is_a_bad_request() {
    TestUser author = register("writer");
    String title = "Same title " + UUID.randomUUID();
    createArticle(author.token, title);

    JsonPath res =
        graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { slug } } }",
            Map.of("input", Map.of("title", title, "description", "d", "body", "b")),
            author.token);

    assertNull(res.get("data.createArticle"));
    assertEquals("BAD_REQUEST", res.getString("errors[0].extensions.errorType"));
    assertEquals(List.of("article name exists"), res.getList("errors[0].extensions.title"));
  }

  @Test
  public void article_query_unknown_slug_returns_error() {
    JsonPath res =
        graphql("{ article(slug: \"no-such-" + UUID.randomUUID() + "\") { slug } }", null, null);

    assertNull(res.get("data.article"));
    assertFalse(res.getList("errors").isEmpty());
    assertEquals(List.of("article"), res.getList("errors[0].path"));
  }

  @Test
  public void author_can_update_article() {
    TestUser author = register("writer");
    String slug = createArticle(author.token, "Original " + UUID.randomUUID());

    JsonPath res =
        graphql(
            "mutation($slug: String!, $c: UpdateArticleInput!) { updateArticle(slug: $slug,"
                + " changes: $c) { article { title body description } } }",
            Map.of("slug", slug, "c", Map.of("body", "new body", "description", "new desc")),
            author.token);

    assertEquals("new body", res.getString("data.updateArticle.article.body"));
    assertEquals("new desc", res.getString("data.updateArticle.article.description"));
  }

  @Test
  public void non_author_cannot_update_article() {
    TestUser author = register("writer");
    TestUser other = register("other");
    String slug = createArticle(author.token, "Mine " + UUID.randomUUID());

    JsonPath res =
        graphql(
            "mutation($slug: String!) { updateArticle(slug: $slug, changes: { body: \"hacked\" })"
                + " { article { body } } }",
            Map.of("slug", slug),
            other.token);

    assertFalse(res.getList("errors").isEmpty());
    JsonPath lookup = graphql("{ article(slug: \"" + slug + "\") { body } }", null, null);
    assertEquals("body of Mine", lookup.getString("data.article.body").substring(0, 12));
  }

  @Test
  public void favorite_then_unfavorite_updates_flag_and_count() {
    TestUser author = register("writer");
    TestUser fan = register("fan");
    String slug = createArticle(author.token, "Likeable " + UUID.randomUUID());

    JsonPath fav =
        graphql(
            "mutation($s: String!) { favoriteArticle(slug: $s) { article { favorited favoritesCount } } }",
            Map.of("s", slug),
            fan.token);
    assertTrue(fav.getBoolean("data.favoriteArticle.article.favorited"));
    assertEquals(1, fav.getInt("data.favoriteArticle.article.favoritesCount"));

    JsonPath byFan = graphql(ARTICLES_PAGE, Map.of("first", 10, "fav", fan.username), null);
    assertEquals(List.of(slug), byFan.getList("data.articles.edges.node.slug"));

    JsonPath unfav =
        graphql(
            "mutation($s: String!) { unfavoriteArticle(slug: $s) { article { favorited favoritesCount } } }",
            Map.of("s", slug),
            fan.token);
    assertFalse(unfav.getBoolean("data.unfavoriteArticle.article.favorited"));
    assertEquals(0, unfav.getInt("data.unfavoriteArticle.article.favoritesCount"));
  }

  @Test
  public void favorite_requires_login() {
    TestUser author = register("writer");
    String slug = createArticle(author.token, "Nobody likes " + UUID.randomUUID());

    JsonPath res =
        graphql(
            "mutation($s: String!) { favoriteArticle(slug: $s) { article { favorited } } }",
            Map.of("s", slug),
            null);

    assertFalse(res.getList("errors").isEmpty());
    JsonPath lookup =
        graphql(
            "{ article(slug: \"" + slug + "\") { favorited favoritesCount } }", null, author.token);
    assertFalse(lookup.getBoolean("data.article.favorited"));
    assertEquals(0, lookup.getInt("data.article.favoritesCount"));
  }

  @Test
  public void author_can_delete_article_and_others_cannot() {
    TestUser author = register("writer");
    TestUser other = register("other");
    String slug = createArticle(author.token, "Short lived " + UUID.randomUUID());
    String delete = "mutation($s: String!) { deleteArticle(slug: $s) { success } }";

    JsonPath denied = graphql(delete, Map.of("s", slug), other.token);
    assertFalse(denied.getList("errors").isEmpty());
    assertEquals(
        slug,
        graphql("{ article(slug: \"" + slug + "\") { slug } }", null, null)
            .getString("data.article.slug"));

    JsonPath ok = graphql(delete, Map.of("s", slug), author.token);
    assertTrue(ok.getBoolean("data.deleteArticle.success"));
    assertNull(
        graphql("{ article(slug: \"" + slug + "\") { slug } }", null, null).get("data.article"));
  }

  @Test
  public void articles_paginate_forward_and_backward_by_cursor() throws InterruptedException {
    TestUser author = register("pager");
    String oldest = createArticle(author.token, "Page one " + author.username);
    Thread.sleep(20);
    String middle = createArticle(author.token, "Page two " + author.username);
    Thread.sleep(20);
    String newest = createArticle(author.token, "Page three " + author.username);

    JsonPath first = graphql(ARTICLES_PAGE, Map.of("first", 2, "author", author.username), null);
    assertEquals(List.of(newest, middle), first.getList("data.articles.edges.node.slug"));
    assertTrue(first.getBoolean("data.articles.pageInfo.hasNextPage"));
    assertFalse(first.getBoolean("data.articles.pageInfo.hasPreviousPage"));
    String endCursor = first.getString("data.articles.pageInfo.endCursor");
    assertEquals(first.getString("data.articles.edges[1].cursor"), endCursor);
    assertEquals(
        first.getString("data.articles.edges[0].cursor"),
        first.getString("data.articles.pageInfo.startCursor"));

    JsonPath second =
        graphql(
            ARTICLES_PAGE, Map.of("first", 2, "after", endCursor, "author", author.username), null);
    assertEquals(List.of(oldest), second.getList("data.articles.edges.node.slug"));
    assertFalse(second.getBoolean("data.articles.pageInfo.hasNextPage"));

    String oldestCursor = second.getString("data.articles.pageInfo.startCursor");
    JsonPath back =
        graphql(
            ARTICLES_PAGE,
            Map.of("last", 1, "before", oldestCursor, "author", author.username),
            null);
    assertEquals(List.of(middle), back.getList("data.articles.edges.node.slug"));
    assertTrue(back.getBoolean("data.articles.pageInfo.hasPreviousPage"));
    assertFalse(back.getBoolean("data.articles.pageInfo.hasNextPage"));

    JsonPath backAll =
        graphql(
            ARTICLES_PAGE,
            Map.of("last", 5, "before", oldestCursor, "author", author.username),
            null);
    assertEquals(List.of(newest, middle), backAll.getList("data.articles.edges.node.slug"));
    assertFalse(backAll.getBoolean("data.articles.pageInfo.hasPreviousPage"));
  }

  @Test
  public void articles_filter_by_tag() {
    TestUser author = register("tagger");
    String tag = "tag" + UUID.randomUUID().toString().substring(0, 8);
    String tagged = createArticle(author.token, "Tagged " + tag, tag);
    createArticle(author.token, "Not tagged " + tag, "other");

    JsonPath res = graphql(ARTICLES_PAGE, Map.of("first", 10, "tag", tag), null);

    assertEquals(List.of(tagged), res.getList("data.articles.edges.node.slug"));
    assertTrue(graphql("{ tags }", null, null).getList("data.tags").contains(tag));
  }

  @Test
  public void articles_without_first_or_last_is_rejected() {
    JsonPath res = graphql("{ articles { edges { cursor } } }", null, null);

    assertNull(res.get("data.articles"));
    assertTrue(res.getString("errors[0].message").contains(PAGING_GUARD));
  }

  @Test
  public void feed_contains_articles_of_followed_authors_only() {
    TestUser author = register("star");
    TestUser stranger = register("stranger");
    TestUser reader = register("reader");
    String followed = createArticle(author.token, "Followed post " + author.username);
    createArticle(stranger.token, "Stranger post " + stranger.username);
    graphql(
        "mutation($u: String!) { followUser(username: $u) { profile { following } } }",
        Map.of("u", author.username),
        reader.token);
    String feedQuery =
        "query($first: Int, $last: Int) { feed(first: $first, last: $last) {"
            + " edges { node { slug author { username following } } }"
            + " pageInfo { hasNextPage hasPreviousPage } } }";

    JsonPath forward = graphql(feedQuery, Map.of("first", 10), reader.token);
    assertEquals(List.of(followed), forward.getList("data.feed.edges.node.slug"));
    assertTrue(forward.getBoolean("data.feed.edges[0].node.author.following"));
    assertFalse(forward.getBoolean("data.feed.pageInfo.hasNextPage"));

    JsonPath backward = graphql(feedQuery, Map.of("last", 10), reader.token);
    assertEquals(List.of(followed), backward.getList("data.feed.edges.node.slug"));
  }

  @Test
  public void feed_is_empty_when_following_nobody() {
    TestUser loner = register("loner");

    JsonPath res =
        graphql(
            "{ feed(first: 5) { edges { cursor } pageInfo { hasNextPage startCursor endCursor } } }",
            null,
            loner.token);

    assertEquals(List.of(), res.getList("data.feed.edges"));
    assertFalse(res.getBoolean("data.feed.pageInfo.hasNextPage"));
    assertNull(res.get("data.feed.pageInfo.startCursor"));
    assertNull(res.get("data.feed.pageInfo.endCursor"));
  }
}
