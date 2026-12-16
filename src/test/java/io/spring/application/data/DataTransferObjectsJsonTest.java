package io.spring.application.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.spring.JacksonCustomizations;
import java.util.Arrays;
import java.util.Collections;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Covers the JSON shape of application/data DTOs against the RealWorld spec (Article, Comment,
// Profile, User schemas) and their pagination cursors.
public class DataTransferObjectsJsonTest {
  private static final DateTime CREATED = new DateTime(2021, 3, 4, 5, 6, 7, DateTimeZone.UTC);
  private static final DateTime UPDATED = new DateTime(2021, 3, 5, 5, 6, 7, DateTimeZone.UTC);

  private ObjectMapper mapper;
  private ProfileData author;

  @BeforeEach
  public void setUp() {
    mapper = new ObjectMapper().registerModule(new JacksonCustomizations.RealWorldModules());
    author = new ProfileData("author-id", "jake", "I work at statefarm", "img.png", true);
  }

  @Test
  public void article_serializes_author_profile_and_iso_utc_dates() {
    ArticleData data =
        new ArticleData(
            "a1",
            "how-to-train",
            "How to train",
            "desc",
            "body",
            true,
            3,
            CREATED,
            UPDATED,
            Arrays.asList("dragons", "training"),
            author);

    JsonNode json = mapper.valueToTree(data);

    assertEquals("how-to-train", json.get("slug").asText());
    assertEquals("How to train", json.get("title").asText());
    assertTrue(json.get("favorited").asBoolean());
    assertEquals(3, json.get("favoritesCount").asInt());
    assertEquals("2021-03-04T05:06:07.000Z", json.get("createdAt").asText());
    assertEquals("2021-03-05T05:06:07.000Z", json.get("updatedAt").asText());
    assertEquals("dragons", json.get("tagList").get(0).asText());
    assertFalse(json.has("profileData"));
    JsonNode authorJson = json.get("author");
    assertEquals("jake", authorJson.get("username").asText());
    assertEquals("I work at statefarm", authorJson.get("bio").asText());
    assertEquals("img.png", authorJson.get("image").asText());
    assertTrue(authorJson.get("following").asBoolean());
    assertFalse(authorJson.has("id"));
  }

  @Test
  public void article_cursor_is_based_on_updated_at() {
    ArticleData data = new ArticleData();
    data.setUpdatedAt(UPDATED);
    data.setCreatedAt(CREATED);
    assertEquals(String.valueOf(UPDATED.getMillis()), data.getCursor().toString());
  }

  @Test
  public void comment_serializes_id_body_author_and_hides_article_id() {
    CommentData data = new CommentData("c1", "Thank you", "article-1", CREATED, UPDATED, author);

    JsonNode json = mapper.valueToTree(data);

    assertEquals("c1", json.get("id").asText());
    assertEquals("Thank you", json.get("body").asText());
    assertEquals("2021-03-04T05:06:07.000Z", json.get("createdAt").asText());
    assertEquals("jake", json.get("author").get("username").asText());
    assertFalse(json.has("articleId"));
    assertFalse(json.get("author").has("id"));
  }

  @Test
  public void comment_cursor_is_based_on_created_at() {
    CommentData data = new CommentData("c1", "b", "a1", CREATED, UPDATED, author);
    assertEquals(String.valueOf(CREATED.getMillis()), data.getCursor().toString());
  }

  @Test
  public void article_list_serializes_articles_and_count() {
    ArticleData data = new ArticleData();
    data.setSlug("s");
    ArticleDataList list = new ArticleDataList(Collections.singletonList(data), 42);

    JsonNode json = mapper.valueToTree(list);

    assertEquals(42, json.get("articlesCount").asInt());
    assertEquals(1, json.get("articles").size());
    assertEquals("s", json.get("articles").get(0).get("slug").asText());
  }

  @Test
  public void user_with_token_copies_user_fields_and_exposes_token_but_not_id() {
    UserData user = new UserData("u1", "jake@jake.jake", "jake", "bio", "img");
    UserWithToken withToken = new UserWithToken(user, "jwt.token.here");

    JsonNode json = mapper.valueToTree(withToken);

    assertEquals("jake@jake.jake", json.get("email").asText());
    assertEquals("jake", json.get("username").asText());
    assertEquals("bio", json.get("bio").asText());
    assertEquals("img", json.get("image").asText());
    assertEquals("jwt.token.here", json.get("token").asText());
    assertFalse(json.has("id"));
  }

  @Test
  public void favorite_count_holds_article_id_and_count() {
    ArticleFavoriteCount count = new ArticleFavoriteCount("a1", 7);
    assertEquals("a1", count.getId());
    assertEquals(7, count.getCount());
    assertEquals(count, new ArticleFavoriteCount("a1", 7));
  }
}
