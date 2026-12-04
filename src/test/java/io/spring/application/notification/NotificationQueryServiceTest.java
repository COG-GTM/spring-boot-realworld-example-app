package io.spring.application.notification;

import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.NotificationQueryService;
import io.spring.application.data.NotificationData;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.notification.NotificationType;
import io.spring.core.user.FollowRelation;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.repository.MyBatisArticleRepository;
import io.spring.infrastructure.repository.MyBatisNotificationRepository;
import io.spring.infrastructure.repository.MyBatisUserRepository;
import java.util.Arrays;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import({
  MyBatisNotificationRepository.class,
  MyBatisUserRepository.class,
  MyBatisArticleRepository.class,
  NotificationQueryService.class
})
public class NotificationQueryServiceTest extends DbTestBase {
  @Autowired private NotificationQueryService notificationQueryService;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private ArticleRepository articleRepository;

  private User author;
  private User actor;
  private Article article;

  @BeforeEach
  public void setUp() {
    author = new User("author@test.com", "author", "123", "", "");
    actor = new User("actor@test.com", "actor", "123", "bio", "image");
    userRepository.save(author);
    userRepository.save(actor);
    article = new Article("title", "desc", "body", Arrays.asList("java"), author.getId());
    articleRepository.save(article);
  }

  @Test
  public void should_fetch_notification_with_actor_and_article() {
    userRepository.saveRelation(new FollowRelation(author.getId(), actor.getId()));
    Notification notification =
        new Notification(author.getId(), actor.getId(), NotificationType.COMMENT, article.getId());
    notificationRepository.save(notification);

    Optional<NotificationData> optional =
        notificationQueryService.findById(notification.getId(), author);
    Assertions.assertTrue(optional.isPresent());
    NotificationData data = optional.get();
    Assertions.assertEquals(NotificationType.COMMENT, data.getType());
    Assertions.assertFalse(data.isRead());
    Assertions.assertEquals(actor.getUsername(), data.getProfileData().getUsername());
    Assertions.assertEquals(actor.getBio(), data.getProfileData().getBio());
    Assertions.assertTrue(data.getProfileData().isFollowing());
    Assertions.assertEquals(article.getSlug(), data.getArticle().getSlug());
    Assertions.assertEquals(article.getTitle(), data.getArticle().getTitle());
  }

  @Test
  public void should_have_no_article_for_follow_notification() {
    Notification notification =
        new Notification(author.getId(), actor.getId(), NotificationType.FOLLOW, null);
    notificationRepository.save(notification);

    NotificationData data = notificationQueryService.findById(notification.getId(), author).get();
    Assertions.assertNull(data.getArticle());
    Assertions.assertFalse(data.getProfileData().isFollowing());
  }

  @Test
  public void should_page_notifications_of_recipient_newest_first() throws Exception {
    Notification[] saved = new Notification[3];
    for (int i = 0; i < 3; i++) {
      saved[i] =
          new Notification(
              author.getId(), actor.getId(), NotificationType.FAVORITE, article.getId());
      notificationRepository.save(saved[i]);
      Thread.sleep(5);
    }
    notificationRepository.save(
        new Notification(actor.getId(), author.getId(), NotificationType.FOLLOW, null));

    CursorPager<NotificationData> firstPage =
        notificationQueryService.findByRecipient(
            author, new CursorPageParameter<>(null, 2, Direction.NEXT));
    Assertions.assertEquals(2, firstPage.getData().size());
    Assertions.assertTrue(firstPage.hasNext());
    Assertions.assertEquals(saved[2].getId(), firstPage.getData().get(0).getId());
    Assertions.assertEquals(saved[1].getId(), firstPage.getData().get(1).getId());

    DateTime endCursor = (DateTime) firstPage.getEndCursor().getData();
    CursorPager<NotificationData> secondPage =
        notificationQueryService.findByRecipient(
            author, new CursorPageParameter<>(endCursor, 2, Direction.NEXT));
    Assertions.assertEquals(1, secondPage.getData().size());
    Assertions.assertFalse(secondPage.hasNext());
    Assertions.assertEquals(saved[0].getId(), secondPage.getData().get(0).getId());

    DateTime startCursor = (DateTime) secondPage.getStartCursor().getData();
    CursorPager<NotificationData> previousPage =
        notificationQueryService.findByRecipient(
            author, new CursorPageParameter<>(startCursor, 1, Direction.PREV));
    Assertions.assertEquals(1, previousPage.getData().size());
    Assertions.assertTrue(previousPage.hasPrevious());
    Assertions.assertEquals(saved[1].getId(), previousPage.getData().get(0).getId());
  }

  @Test
  public void should_count_unread_notifications() {
    Notification read =
        new Notification(author.getId(), actor.getId(), NotificationType.FOLLOW, null);
    notificationRepository.save(read);
    notificationRepository.save(
        new Notification(author.getId(), actor.getId(), NotificationType.COMMENT, article.getId()));
    notificationRepository.markRead(read);

    Assertions.assertEquals(1, notificationQueryService.countUnread(author));
    Assertions.assertEquals(0, notificationQueryService.countUnread(actor));
  }

  @Test
  public void should_return_empty_page_when_recipient_has_no_notifications() {
    CursorPager<NotificationData> page =
        notificationQueryService.findByRecipient(
            author, new CursorPageParameter<>(null, 20, Direction.NEXT));
    Assertions.assertTrue(page.getData().isEmpty());
    Assertions.assertFalse(page.hasNext());
    Assertions.assertNull(page.getStartCursor());
  }

  @Test
  public void should_return_empty_when_notification_not_found() {
    Assertions.assertFalse(notificationQueryService.findById("missing", author).isPresent());
  }

  @Test
  public void should_keep_notification_without_article_after_article_deleted() {
    Notification notification =
        new Notification(author.getId(), actor.getId(), NotificationType.COMMENT, article.getId());
    notificationRepository.save(notification);
    articleRepository.remove(article);

    NotificationData data = notificationQueryService.findById(notification.getId(), author).get();
    Assertions.assertEquals(NotificationType.COMMENT, data.getType());
    Assertions.assertNull(data.getArticle());
    Assertions.assertEquals(1, notificationQueryService.countUnread(author));
  }
}
