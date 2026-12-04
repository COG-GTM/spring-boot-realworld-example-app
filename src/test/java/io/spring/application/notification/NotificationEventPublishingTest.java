package io.spring.application.notification;

import io.spring.application.NotificationQueryService;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.favorite.ArticleFavoritedEvent;
import io.spring.core.user.User;
import io.spring.core.user.UserFollowedEvent;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.repository.MyBatisArticleRepository;
import io.spring.infrastructure.repository.MyBatisNotificationRepository;
import io.spring.infrastructure.repository.MyBatisUserRepository;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The handler writes on its own connection, so this test uses a shared-cache SQLite database (a
 * plain in-memory one is private to each connection) and no test-managed transaction.
 */
@Import({
  NotificationEventHandler.class,
  NotificationQueryService.class,
  MyBatisNotificationRepository.class,
  MyBatisArticleRepository.class,
  MyBatisUserRepository.class
})
@TestPropertySource(
    properties =
        "spring.datasource.url=jdbc:sqlite:file:notification-events?mode=memory&cache=shared")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class NotificationEventPublishingTest extends DbTestBase {
  @Autowired private ApplicationEventPublisher eventPublisher;
  @Autowired private NotificationQueryService notificationQueryService;
  @Autowired private UserRepository userRepository;
  @Autowired private ArticleRepository articleRepository;
  @Autowired private PlatformTransactionManager transactionManager;

  private User author;
  private User fan;
  private Article article;

  @BeforeEach
  public void setUp() {
    String seed = UUID.randomUUID().toString();
    author = new User("author-" + seed + "@test.com", "author-" + seed, "123", "", "");
    fan = new User("fan-" + seed + "@test.com", "fan-" + seed, "123", "", "");
    userRepository.save(author);
    userRepository.save(fan);
    article = new Article("title " + seed, "desc", "body", Arrays.asList("java"), author.getId());
    articleRepository.save(article);
  }

  @Test
  public void should_persist_notification_after_transaction_commits() {
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              eventPublisher.publishEvent(new ArticleFavoritedEvent(article.getId(), fan.getId()));
              Assertions.assertEquals(0, notificationQueryService.countUnread(author));
            });

    Assertions.assertEquals(1, notificationQueryService.countUnread(author));
  }

  @Test
  public void should_not_persist_notification_when_transaction_rolls_back() {
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              eventPublisher.publishEvent(new ArticleFavoritedEvent(article.getId(), fan.getId()));
              status.setRollbackOnly();
            });

    Assertions.assertEquals(0, notificationQueryService.countUnread(author));
  }

  @Test
  public void should_persist_notification_when_published_outside_transaction() {
    eventPublisher.publishEvent(new UserFollowedEvent(fan.getId(), author.getId()));

    Assertions.assertEquals(1, notificationQueryService.countUnread(author));
  }
}
