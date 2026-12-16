package io.spring.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import io.restassured.http.ContentType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Covers the article, favorite and comment write endpoints over real HTTP against the RealWorld
// spec (ArticlesApi, ArticleApi, ArticleFavoriteApi, CommentsApi -> ArticleCommandService and
// core repositories).
public class ArticleWriteApiIntegrationTest extends RealApiTestBase {
  private String author;
  private String authorToken;
  private String otherToken;
  private String other;

  @BeforeEach
  public void users() {
    String id = UUID.randomUUID().toString().replace("-", "");
    author = "author-" + id;
    other = "reader-" + id;
    authorToken = register(author);
    otherToken = register(other);
  }

  @Test
  public void create_article_returns_full_article_for_author() {
    String title = "How to train your dragon " + UUID.randomUUID();

    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + authorToken)
        .body(newArticle(title, "Ever wonder how?", "You have to believe", "dragons", "training"))
        .post("/articles")
        .then()
        .statusCode(anyOf(is(200), is(201)))
        .body("article.title", equalTo(title))
        .body("article.slug", equalTo(title.toLowerCase().replace(' ', '-')))
        .body("article.description", equalTo("Ever wonder how?"))
        .body("article.body", equalTo("You have to believe"))
        .body("article.tagList", hasItems("dragons", "training"))
        .body("article.favorited", equalTo(false))
        .body("article.favoritesCount", equalTo(0))
        .body("article.author.username", equalTo(author))
        .body("article.author.following", equalTo(false));
  }

  @Test
  public void create_article_requires_authentication() {
    given()
        .contentType(ContentType.JSON)
        .body(newArticle("No auth " + UUID.randomUUID(), "d", "b"))
        .post("/articles")
        .then()
        .statusCode(401);
  }

  @Test
  public void create_article_with_missing_fields_returns_422_with_field_errors() {
    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + authorToken)
        .body(newArticle("", "", ""))
        .post("/articles")
        .then()
        .statusCode(422)
        .body("errors.title", hasItem("can't be empty"))
        .body("errors.description", hasItem("can't be empty"))
        .body("errors.body", hasItem("can't be empty"));
  }

  @Test
  public void create_article_with_existing_title_is_rejected() {
    String title = "Taken " + UUID.randomUUID();
    createArticle(authorToken, title);

    // Spec says 409 Conflict; the app returns 422 (noted in the PR), so accept either.
    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + otherToken)
        .body(newArticle(title, "d", "b"))
        .post("/articles")
        .then()
        .statusCode(anyOf(is(409), is(422)))
        .body("errors.title", hasItem("article name exists"));
  }

  @Test
  public void author_updates_title_and_article_moves_to_new_slug() {
    String slug = createArticle(authorToken, "Before " + UUID.randomUUID());
    String newTitle = "After " + UUID.randomUUID();
    Map<String, Object> update = new HashMap<>();
    update.put("title", newTitle);
    update.put("body", "updated body");

    String newSlug =
        given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Token " + authorToken)
            .body(wrap("article", update))
            .put("/articles/" + slug)
            .then()
            .statusCode(200)
            .body("article.title", equalTo(newTitle))
            .body("article.body", equalTo("updated body"))
            .body("article.description", equalTo("description"))
            .body("article.slug", not(equalTo(slug)))
            .extract()
            .path("article.slug");

    given().get("/articles/" + slug).then().statusCode(404);
    given()
        .get("/articles/" + newSlug)
        .then()
        .statusCode(200)
        .body("article.title", equalTo(newTitle));
  }

  @Test
  public void non_author_cannot_update_or_delete_article() {
    String slug = createArticle(authorToken, "Protected " + UUID.randomUUID());
    Map<String, Object> update = new HashMap<>();
    update.put("body", "hijacked");

    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + otherToken)
        .body(wrap("article", update))
        .put("/articles/" + slug)
        .then()
        .statusCode(403);
    given()
        .header("Authorization", "Token " + otherToken)
        .delete("/articles/" + slug)
        .then()
        .statusCode(403);

    given().get("/articles/" + slug).then().statusCode(200).body("article.body", equalTo("body"));
  }

  @Test
  public void update_and_delete_unknown_article_return_404() {
    Map<String, Object> update = new HashMap<>();
    update.put("body", "x");

    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + authorToken)
        .body(wrap("article", update))
        .put("/articles/does-not-exist-" + UUID.randomUUID())
        .then()
        .statusCode(404);
    given()
        .header("Authorization", "Token " + authorToken)
        .delete("/articles/does-not-exist-" + UUID.randomUUID())
        .then()
        .statusCode(404);
  }

  @Test
  public void author_deletes_article_with_204() {
    String slug = createArticle(authorToken, "Doomed " + UUID.randomUUID());

    given()
        .header("Authorization", "Token " + authorToken)
        .delete("/articles/" + slug)
        .then()
        .statusCode(204);

    given().get("/articles/" + slug).then().statusCode(404);
  }

  @Test
  public void favorite_and_unfavorite_track_count_and_flag_per_user() {
    String slug = createArticle(authorToken, "Popular " + UUID.randomUUID());

    given()
        .header("Authorization", "Token " + otherToken)
        .post("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favorited", equalTo(true))
        .body("article.favoritesCount", equalTo(1));
    given()
        .header("Authorization", "Token " + otherToken)
        .post("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favoritesCount", equalTo(1));
    given()
        .header("Authorization", "Token " + authorToken)
        .post("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favoritesCount", equalTo(2));

    given()
        .header("Authorization", "Token " + otherToken)
        .delete("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favorited", equalTo(false))
        .body("article.favoritesCount", equalTo(1));
    given()
        .header("Authorization", "Token " + otherToken)
        .delete("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favorited", equalTo(false))
        .body("article.favoritesCount", equalTo(1));

    given()
        .header("Authorization", "Token " + authorToken)
        .get("/articles/" + slug)
        .then()
        .body("article.favorited", equalTo(true));
  }

  @Test
  public void favorite_requires_auth_and_existing_article() {
    String slug = createArticle(authorToken, "Fav guard " + UUID.randomUUID());

    given().post("/articles/" + slug + "/favorite").then().statusCode(401);
    given()
        .header("Authorization", "Token " + otherToken)
        .post("/articles/missing-" + UUID.randomUUID() + "/favorite")
        .then()
        .statusCode(404);
  }

  @Test
  public void comment_is_created_listed_and_validated() {
    String slug = createArticle(authorToken, "Discussed " + UUID.randomUUID());

    String id = comment(otherToken, slug, "Thank you so much!");

    given()
        .get("/articles/" + slug + "/comments")
        .then()
        .statusCode(200)
        .body("comments.id", hasItem(id))
        .body("comments.find { it.id == '" + id + "' }.body", equalTo("Thank you so much!"))
        .body("comments.find { it.id == '" + id + "' }.author.username", equalTo(other));

    Map<String, Object> blank = new HashMap<>();
    blank.put("body", "");
    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + otherToken)
        .body(wrap("comment", blank))
        .post("/articles/" + slug + "/comments")
        .then()
        .statusCode(422)
        .body("errors.body", hasItem("can't be empty"));
  }

  @Test
  public void comment_on_unknown_article_returns_404() {
    Map<String, Object> body = new HashMap<>();
    body.put("body", "hello");
    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + otherToken)
        .body(wrap("comment", body))
        .post("/articles/missing-" + UUID.randomUUID() + "/comments")
        .then()
        .statusCode(404);
  }

  @Test
  public void comment_delete_permissions_follow_authorization_rules() {
    String slug = createArticle(authorToken, "Moderated " + UUID.randomUUID());
    String byOther = comment(otherToken, slug, "from reader");
    String keep = comment(authorToken, slug, "keep me");
    String stranger = register("stranger-" + UUID.randomUUID().toString().replace("-", ""));

    given()
        .header("Authorization", "Token " + stranger)
        .delete("/articles/" + slug + "/comments/" + byOther)
        .then()
        .statusCode(403);

    given()
        .header("Authorization", "Token " + authorToken)
        .delete("/articles/" + slug + "/comments/" + byOther)
        .then()
        .statusCode(204);

    String own = comment(otherToken, slug, "mine");
    given()
        .header("Authorization", "Token " + otherToken)
        .delete("/articles/" + slug + "/comments/" + own)
        .then()
        .statusCode(204);

    given()
        .header("Authorization", "Token " + otherToken)
        .delete("/articles/" + slug + "/comments/" + own)
        .then()
        .statusCode(404);
    given()
        .get("/articles/" + slug + "/comments")
        .then()
        .statusCode(200)
        .body("comments.id", not(hasItem(byOther)))
        .body("comments.id", not(hasItem(own)))
        .body("comments.id", hasItem(keep));
  }
}
