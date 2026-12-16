package io.spring.core.favorite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

// Covers ArticleFavorite value semantics (core/favorite/ArticleFavorite.java): a favorite is the
// (article, user) pair, matching the article_favorites primary key in V1__create_tables.sql.
public class ArticleFavoriteTest {

  @Test
  public void favorite_holds_article_and_user() {
    ArticleFavorite favorite = new ArticleFavorite("article-1", "user-1");
    assertEquals("article-1", favorite.getArticleId());
    assertEquals("user-1", favorite.getUserId());
  }

  @Test
  public void same_article_and_user_is_the_same_favorite() {
    ArticleFavorite a = new ArticleFavorite("article-1", "user-1");
    ArticleFavorite b = new ArticleFavorite("article-1", "user-1");
    assertEquals(a, b);
    assertEquals(a.hashCode(), b.hashCode());
  }

  @Test
  public void different_article_or_user_is_a_different_favorite() {
    ArticleFavorite base = new ArticleFavorite("article-1", "user-1");
    assertNotEquals(base, new ArticleFavorite("article-2", "user-1"));
    assertNotEquals(base, new ArticleFavorite("article-1", "user-2"));
  }
}
