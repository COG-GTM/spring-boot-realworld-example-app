package io.spring.core.comment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

// Covers Comment construction and identity (core/comment/Comment.java).
public class CommentTest {

  @Test
  public void new_comment_links_body_author_and_article() {
    Comment comment = new Comment("great post", "user-1", "article-1");

    assertNotNull(comment.getId());
    assertNotNull(comment.getCreatedAt());
    assertEquals("great post", comment.getBody());
    assertEquals("user-1", comment.getUserId());
    assertEquals("article-1", comment.getArticleId());
  }

  @Test
  public void comments_are_equal_only_by_id() {
    Comment a = new Comment("same", "user-1", "article-1");
    Comment b = new Comment("same", "user-1", "article-1");

    assertNotEquals(a.getId(), b.getId());
    assertNotEquals(a, b);
    assertEquals(a, a);
  }
}
