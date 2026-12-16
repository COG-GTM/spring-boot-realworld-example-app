package io.spring.core.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.spring.core.article.Article;
import io.spring.core.comment.Comment;
import io.spring.core.user.User;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Covers write permissions in core/service/AuthorizationService.java (RealWorld spec: only the
// author updates/deletes an article; a comment can be deleted by its author or the article author).
public class AuthorizationServiceTest {
  private User articleAuthor;
  private User commenter;
  private User stranger;
  private Article article;
  private Comment comment;

  @BeforeEach
  public void setUp() {
    articleAuthor = new User("author@example.com", "author", "pw", "", "");
    commenter = new User("commenter@example.com", "commenter", "pw", "", "");
    stranger = new User("stranger@example.com", "stranger", "pw", "", "");
    article = new Article("t", "d", "b", Collections.emptyList(), articleAuthor.getId());
    comment = new Comment("nice", commenter.getId(), article.getId());
  }

  @Test
  public void only_the_article_author_can_write_the_article() {
    assertTrue(AuthorizationService.canWriteArticle(articleAuthor, article));
    assertFalse(AuthorizationService.canWriteArticle(commenter, article));
    assertFalse(AuthorizationService.canWriteArticle(stranger, article));
  }

  @Test
  public void comment_author_can_write_own_comment() {
    assertTrue(AuthorizationService.canWriteComment(commenter, article, comment));
  }

  @Test
  public void article_author_can_write_any_comment_on_their_article() {
    assertTrue(AuthorizationService.canWriteComment(articleAuthor, article, comment));
  }

  @Test
  public void other_users_cannot_write_the_comment() {
    assertFalse(AuthorizationService.canWriteComment(stranger, article, comment));
  }
}
