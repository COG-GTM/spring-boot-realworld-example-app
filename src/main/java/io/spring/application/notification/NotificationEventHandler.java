package io.spring.application.notification;

import io.spring.core.article.ArticleRepository;
import io.spring.core.comment.CommentCreatedEvent;
import io.spring.core.favorite.ArticleFavoritedEvent;
import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.notification.NotificationType;
import io.spring.core.user.UserFollowedEvent;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Runs after the publishing transaction commits; {@code fallbackExecution} also handles events
 * published outside a transaction, which is how the controllers and mutations publish today. Save
 * failures are logged rather than thrown so they never fail the action that triggered them.
 */
@Slf4j
@Component
@AllArgsConstructor
public class NotificationEventHandler {
  private NotificationRepository notificationRepository;
  private ArticleRepository articleRepository;

  @TransactionalEventListener(fallbackExecution = true)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onCommentCreated(CommentCreatedEvent event) {
    articleRepository
        .findById(event.getArticleId())
        .ifPresent(
            article ->
                notify(
                    article.getUserId(),
                    event.getActorId(),
                    NotificationType.COMMENT,
                    article.getId()));
  }

  @TransactionalEventListener(fallbackExecution = true)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onArticleFavorited(ArticleFavoritedEvent event) {
    articleRepository
        .findById(event.getArticleId())
        .ifPresent(
            article ->
                notify(
                    article.getUserId(),
                    event.getActorId(),
                    NotificationType.FAVORITE,
                    article.getId()));
  }

  @TransactionalEventListener(fallbackExecution = true)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onUserFollowed(UserFollowedEvent event) {
    notify(event.getFollowedId(), event.getFollowerId(), NotificationType.FOLLOW, null);
  }

  private void notify(String recipientId, String actorId, NotificationType type, String articleId) {
    if (recipientId == null || recipientId.equals(actorId)) {
      return;
    }
    try {
      notificationRepository.save(new Notification(recipientId, actorId, type, articleId));
    } catch (RuntimeException e) {
      log.warn("Failed to save {} notification", type, e);
    }
  }
}
