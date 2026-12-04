package io.spring.api;

import static io.restassured.module.mockmvc.RestAssuredMockMvc.given;
import static org.hamcrest.core.IsEqual.equalTo;
import static org.hamcrest.core.IsNull.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.spring.JacksonCustomizations;
import io.spring.api.security.WebSecurityConfig;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.NotificationQueryService;
import io.spring.application.data.NotificationArticleData;
import io.spring.application.data.NotificationData;
import io.spring.application.data.ProfileData;
import io.spring.core.notification.Notification;
import io.spring.core.notification.NotificationRepository;
import io.spring.core.notification.NotificationType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(NotificationsApi.class)
@Import({WebSecurityConfig.class, JacksonCustomizations.class})
public class NotificationsApiTest extends TestWithCurrentUser {
  @Autowired private MockMvc mvc;

  @MockBean private NotificationQueryService notificationQueryService;

  @MockBean private NotificationRepository notificationRepository;

  private Notification notification;
  private NotificationData notificationData;

  @BeforeEach
  public void setUp() throws Exception {
    super.setUp();
    RestAssuredMockMvc.mockMvc(mvc);
    notification =
        new Notification(user.getId(), "actor-id", NotificationType.COMMENT, "article-id");
    notificationData =
        new NotificationData(
            notification.getId(),
            NotificationType.COMMENT,
            null,
            notification.getCreatedAt(),
            new ProfileData("actor-id", "actor", "bio", "image", false),
            new NotificationArticleData("article-slug", "Article title"));
  }

  @Test
  public void should_list_notifications_of_current_user() throws Exception {
    when(notificationQueryService.findByRecipient(eq(user), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(notificationData), Direction.NEXT, true));

    given()
        .header("Authorization", "Token " + token)
        .when()
        .get("/notifications?limit=1")
        .prettyPeek()
        .then()
        .statusCode(200)
        .body("notifications[0].id", equalTo(notification.getId()))
        .body("notifications[0].type", equalTo("COMMENT"))
        .body("notifications[0].read", equalTo(false))
        .body("notifications[0].actor.username", equalTo("actor"))
        .body("notifications[0].article.slug", equalTo("article-slug"))
        .body("notifications[0].article.title", equalTo("Article title"))
        .body("pageInfo.hasNext", equalTo(true))
        .body(
            "pageInfo.endCursor", equalTo(String.valueOf(notification.getCreatedAt().getMillis())));

    verify(notificationQueryService)
        .findByRecipient(
            eq(user), argThat(page -> page.getLimit() == 1 && page.getCursor() == null));
  }

  @Test
  public void should_pass_before_cursor_as_previous_page() throws Exception {
    DateTime cursor = new DateTime();
    when(notificationQueryService.findByRecipient(eq(user), any()))
        .thenReturn(new CursorPager<>(new ArrayList<>(), Direction.PREV, false));

    given()
        .header("Authorization", "Token " + token)
        .when()
        .get("/notifications?before=" + cursor.getMillis())
        .then()
        .statusCode(200)
        .body("notifications.size()", equalTo(0))
        .body("pageInfo.startCursor", nullValue());

    verify(notificationQueryService)
        .findByRecipient(
            eq(user),
            argThat(page -> !page.isNext() && page.getCursor().getMillis() == cursor.getMillis()));
  }

  @Test
  public void should_get_400_with_invalid_cursor() throws Exception {
    given()
        .header("Authorization", "Token " + token)
        .when()
        .get("/notifications?after=not-a-cursor")
        .then()
        .statusCode(400);
  }

  @Test
  public void should_get_401_without_login() throws Exception {
    RestAssuredMockMvc.when().get("/notifications").then().statusCode(401);
    RestAssuredMockMvc.when().get("/notifications/unread-count").then().statusCode(401);
  }

  @Test
  public void should_get_unread_count() throws Exception {
    when(notificationQueryService.countUnread(eq(user))).thenReturn(3);

    given()
        .header("Authorization", "Token " + token)
        .when()
        .get("/notifications/unread-count")
        .then()
        .statusCode(200)
        .body("count", equalTo(3));
  }

  @Test
  public void should_mark_notification_read() throws Exception {
    when(notificationRepository.findById(eq(notification.getId())))
        .thenReturn(Optional.of(notification));
    notificationData.setReadAt(new DateTime());
    when(notificationQueryService.findById(eq(notification.getId()), eq(user)))
        .thenReturn(Optional.of(notificationData));

    given()
        .header("Authorization", "Token " + token)
        .when()
        .post("/notifications/{id}/read", notification.getId())
        .then()
        .statusCode(200)
        .body("notification.id", equalTo(notification.getId()))
        .body("notification.read", equalTo(true));

    verify(notificationRepository).markRead(eq(notification));
  }

  @Test
  public void should_get_404_when_marking_missing_notification_read() throws Exception {
    when(notificationRepository.findById(eq("missing"))).thenReturn(Optional.empty());

    given()
        .header("Authorization", "Token " + token)
        .when()
        .post("/notifications/{id}/read", "missing")
        .then()
        .statusCode(404);
  }

  @Test
  public void should_get_403_when_marking_notification_of_another_user_read() throws Exception {
    Notification othersNotification =
        new Notification("someone-else", "actor-id", NotificationType.FOLLOW, null);
    when(notificationRepository.findById(eq(othersNotification.getId())))
        .thenReturn(Optional.of(othersNotification));

    given()
        .header("Authorization", "Token " + token)
        .when()
        .post("/notifications/{id}/read", othersNotification.getId())
        .then()
        .statusCode(403);

    verify(notificationRepository, never()).markRead(any());
  }

  @Test
  public void should_mark_all_notifications_read() throws Exception {
    when(notificationRepository.markAllRead(eq(user.getId()))).thenReturn(2);

    given()
        .header("Authorization", "Token " + token)
        .when()
        .post("/notifications/read")
        .then()
        .statusCode(200)
        .body("updated", equalTo(2));
  }
}
