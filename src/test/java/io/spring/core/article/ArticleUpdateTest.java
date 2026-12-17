package io.spring.core.article;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.joda.time.DateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Covers Article construction and partial update rules (core/article/Article.java; RealWorld
// spec "Update Article": optional fields, slug follows the title).
public class ArticleUpdateTest {
  private static final DateTime CREATED_AT = new DateTime(2020, 1, 1, 0, 0);

  private Article article;

  @BeforeEach
  public void setUp() {
    article =
        new Article(
            "Original Title", "orig desc", "orig body", Arrays.asList("java"), "u1", CREATED_AT);
  }

  @Test
  public void new_article_starts_with_updated_at_equal_to_created_at() {
    assertEquals(CREATED_AT, article.getCreatedAt());
    assertEquals(CREATED_AT, article.getUpdatedAt());
    assertEquals("u1", article.getUserId());
  }

  @Test
  public void duplicate_tags_are_collapsed() {
    Article tagged =
        new Article("t", "d", "b", Arrays.asList("java", "spring", "java"), "u1", CREATED_AT);
    assertEquals(2, tagged.getTags().size());
    assertTrue(tagged.getTags().contains(new Tag("java")));
    assertTrue(tagged.getTags().contains(new Tag("spring")));
  }

  @Test
  public void updating_title_changes_slug_and_updated_at() {
    article.update("Brand New Title", "", "");

    assertEquals("Brand New Title", article.getTitle());
    assertEquals("brand-new-title", article.getSlug());
    assertEquals("orig desc", article.getDescription());
    assertEquals("orig body", article.getBody());
    assertTrue(article.getUpdatedAt().isAfter(CREATED_AT));
    assertEquals(CREATED_AT, article.getCreatedAt());
  }

  @Test
  public void updating_only_description_keeps_title_and_slug() {
    article.update("", "new desc", null);

    assertEquals("Original Title", article.getTitle());
    assertEquals("original-title", article.getSlug());
    assertEquals("new desc", article.getDescription());
    assertEquals("orig body", article.getBody());
    assertTrue(article.getUpdatedAt().isAfter(CREATED_AT));
  }

  @Test
  public void updating_only_body_keeps_other_fields() {
    article.update(null, null, "new body");

    assertEquals("Original Title", article.getTitle());
    assertEquals("orig desc", article.getDescription());
    assertEquals("new body", article.getBody());
    assertTrue(article.getUpdatedAt().isAfter(CREATED_AT));
  }

  @Test
  public void empty_or_null_update_changes_nothing() {
    article.update("", null, "");

    assertEquals("Original Title", article.getTitle());
    assertEquals("original-title", article.getSlug());
    assertEquals("orig desc", article.getDescription());
    assertEquals("orig body", article.getBody());
    assertEquals(CREATED_AT, article.getUpdatedAt());
  }

  @Test
  public void articles_are_equal_only_by_id() {
    Article sameContent =
        new Article(
            "Original Title", "orig desc", "orig body", Arrays.asList("java"), "u1", CREATED_AT);
    assertNotEquals(article, sameContent);
    assertNotEquals(article.getId(), sameContent.getId());

    String idBefore = article.getId();
    article.update("Other", "other", "other");
    assertEquals(idBefore, article.getId());
  }

  @Test
  public void tags_are_equal_by_name_regardless_of_id() {
    Tag a = new Tag("java");
    Tag b = new Tag("java");
    assertNotEquals(a.getId(), b.getId());
    assertEquals(a, b);
    assertEquals(a.hashCode(), b.hashCode());
    assertNotEquals(a, new Tag("kotlin"));
  }
}
