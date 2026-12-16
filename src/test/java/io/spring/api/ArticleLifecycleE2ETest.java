package io.spring.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import io.restassured.http.ContentType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// End-to-end RealWorld article flow over HTTP: sign up -> log in -> create -> read -> list ->
// update -> favorite -> comment -> delete comment -> unfavorite -> delete (README + RealWorld
// spec).
public class ArticleLifecycleE2ETest extends RealApiTestBase {

  @Test
  public void writer_and_reader_go_through_the_full_article_lifecycle() {
    String id = UUID.randomUUID().toString().replace("-", "");
    String writer = "writer-" + id;
    register(writer);
    String readerToken = register("reader-" + id);

    Map<String, Object> login = new HashMap<>();
    login.put("email", writer + "@example.com");
    login.put("password", "secret-" + writer);
    String writerToken =
        given()
            .contentType(ContentType.JSON)
            .body(wrap("user", login))
            .post("/users/login")
            .then()
            .statusCode(200)
            .body("user.username", equalTo(writer))
            .extract()
            .path("user.token");

    String title = "E2E dragons " + id;
    String tag = "e2e-" + id;
    String slug =
        given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Token " + writerToken)
            .body(newArticle(title, "Ever wonder how?", "You have to believe", tag))
            .post("/articles")
            .then()
            .statusCode(anyOf(is(200), is(201)))
            .extract()
            .path("article.slug");
    String otherSlug = createArticle(writerToken, "E2E other " + id);
    createArticle(readerToken, "E2E by reader " + id);

    given()
        .get("/articles/" + slug)
        .then()
        .statusCode(200)
        .body("article.title", equalTo(title))
        .body("article.author.username", equalTo(writer))
        .body("article.tagList", hasItem(tag));

    given()
        .queryParam("tag", tag)
        .get("/articles")
        .then()
        .statusCode(200)
        .body("articlesCount", equalTo(1))
        .body("articles", hasSize(1))
        .body("articles[0].slug", equalTo(slug));

    Map<String, Object> update = new HashMap<>();
    update.put("description", "Updated description");
    given()
        .contentType(ContentType.JSON)
        .header("Authorization", "Token " + writerToken)
        .body(wrap("article", update))
        .put("/articles/" + slug)
        .then()
        .statusCode(200)
        .body("article.slug", equalTo(slug))
        .body("article.description", equalTo("Updated description"));

    given()
        .header("Authorization", "Token " + readerToken)
        .post("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favorited", equalTo(true))
        .body("article.favoritesCount", equalTo(1));
    given()
        .header("Authorization", "Token " + writerToken)
        .post("/articles/" + otherSlug + "/favorite")
        .then()
        .statusCode(200);
    given()
        .queryParam("favorited", "reader-" + id)
        .get("/articles")
        .then()
        .statusCode(200)
        .body("articlesCount", equalTo(1))
        .body("articles", hasSize(1))
        .body("articles[0].slug", equalTo(slug));
    given()
        .queryParam("author", writer)
        .get("/articles")
        .then()
        .statusCode(200)
        .body("articlesCount", equalTo(2))
        .body("articles", hasSize(2))
        .body("articles.slug", hasItems(slug, otherSlug));

    String commentId = comment(readerToken, slug, "Loved it");
    given()
        .get("/articles/" + slug + "/comments")
        .then()
        .statusCode(200)
        .body("comments", hasSize(1))
        .body("comments[0].body", equalTo("Loved it"));

    given()
        .header("Authorization", "Token " + readerToken)
        .delete("/articles/" + slug + "/comments/" + commentId)
        .then()
        .statusCode(204);
    given().get("/articles/" + slug + "/comments").then().body("comments", hasSize(0));

    given()
        .header("Authorization", "Token " + readerToken)
        .delete("/articles/" + slug + "/favorite")
        .then()
        .statusCode(200)
        .body("article.favoritesCount", equalTo(0));

    given()
        .header("Authorization", "Token " + writerToken)
        .delete("/articles/" + slug)
        .then()
        .statusCode(204);
    given().get("/articles/" + slug).then().statusCode(404);
    given().queryParam("tag", tag).get("/articles").then().body("articlesCount", equalTo(0));
  }
}
