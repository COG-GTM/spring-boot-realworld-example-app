package io.spring.application.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.comment.CommentCreatedEvent;
import io.spring.core.favorite.ArticleFavoritedEvent;
import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.notification.NotificationType;
import io.spring.core.user.UserFollowedEvent;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class NotificationEventHandlerTest {
  private NotificationRepository notificationRepository;
  private ArticleRepository articleRepository;
  private NotificationEventHandler handler;
  private Article article;

  @BeforeEach
  public void setUp() {
    notificationRepository = mock(NotificationRepository.class);
    articleRepository = mock(ArticleRepository.class);
    handler = new NotificationEventHandler(notificationRepository, articleRepository);
    article = new Article("title", "desc", "body", Arrays.asList("java"), "author");
    when(articleRepository.findById(article.getId())).thenReturn(Optional.of(article));
  }

  private Notification savedNotification() {
    ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(captor.capture());
    return captor.getValue();
  }

  @Test
  public void should_notify_article_author_on_comment() {
    handler.onCommentCreated(new CommentCreatedEvent("comment", article.getId(), "commenter"));

    Notification notification = savedNotification();
    Assertions.assertEquals("author", notification.getRecipientId());
    Assertions.assertEquals("commenter", notification.getActorId());
    Assertions.assertEquals(NotificationType.COMMENT, notification.getType());
    Assertions.assertEquals(article.getId(), notification.getArticleId());
  }

  @Test
  public void should_notify_article_author_on_favorite() {
    handler.onArticleFavorited(new ArticleFavoritedEvent(article.getId(), "fan"));

    Notification notification = savedNotification();
    Assertions.assertEquals("author", notification.getRecipientId());
    Assertions.assertEquals("fan", notification.getActorId());
    Assertions.assertEquals(NotificationType.FAVORITE, notification.getType());
    Assertions.assertEquals(article.getId(), notification.getArticleId());
  }

  @Test
  public void should_notify_followed_user_on_follow() {
    handler.onUserFollowed(new UserFollowedEvent("follower", "followed"));

    Notification notification = savedNotification();
    Assertions.assertEquals("followed", notification.getRecipientId());
    Assertions.assertEquals("follower", notification.getActorId());
    Assertions.assertEquals(NotificationType.FOLLOW, notification.getType());
    Assertions.assertNull(notification.getArticleId());
  }

  @Test
  public void should_skip_self_notifications() {
    handler.onCommentCreated(new CommentCreatedEvent("comment", article.getId(), "author"));
    handler.onArticleFavorited(new ArticleFavoritedEvent(article.getId(), "author"));
    handler.onUserFollowed(new UserFollowedEvent("same", "same"));

    verify(notificationRepository, never()).save(any());
  }

  @Test
  public void should_skip_when_article_not_found() {
    handler.onArticleFavorited(new ArticleFavoritedEvent("missing", "fan"));

    verify(notificationRepository, never()).save(any());
  }

  @Test
  public void should_not_propagate_save_failures() {
    doThrow(new RuntimeException("db down")).when(notificationRepository).save(any());

    Assertions.assertDoesNotThrow(
        () -> handler.onUserFollowed(new UserFollowedEvent("follower", "followed")));
  }
}
