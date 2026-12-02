package io.spring.graphql;

import static io.spring.TestHelper.articleDataFixture;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import graphql.execution.DataFetcherResult;
import io.spring.application.ArticleQueryService;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.data.ArticleData;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.graphql.types.ArticlesConnection;
import io.spring.graphql.types.PageInfo;
import java.util.ArrayList;
import java.util.Arrays;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

public class ArticleDatafetcherTest {
  private ArticleQueryService articleQueryService;
  private ArticleDatafetcher articleDatafetcher;
  private User user;

  @BeforeEach
  public void setUp() {
    articleQueryService = mock(ArticleQueryService.class);
    articleDatafetcher = new ArticleDatafetcher(articleQueryService, mock(UserRepository.class));
    user = new User("john@jacob.com", "johnjacob", "123", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, AuthorityUtils.NO_AUTHORITIES));
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private ArticleData articleAt(String seed, DateTime updatedAt) {
    ArticleData data = articleDataFixture(seed, user);
    data.setUpdatedAt(updatedAt);
    return data;
  }

  @Test
  public void should_build_page_info_from_cursor_pager_when_paging_forward() {
    ArticleData first = articleAt("1", new DateTime(2000L));
    ArticleData second = articleAt("2", new DateTime(1000L));
    when(articleQueryService.findUserFeedWithCursor(eq(user), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(first, second), Direction.NEXT, true));

    DataFetcherResult<ArticlesConnection> result =
        articleDatafetcher.getFeed(2, null, null, null, null);

    PageInfo pageInfo = result.getData().getPageInfo();
    Assertions.assertEquals("2000", pageInfo.getStartCursor());
    Assertions.assertEquals("1000", pageInfo.getEndCursor());
    Assertions.assertTrue(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
    Assertions.assertEquals(2, result.getData().getEdges().size());
    Assertions.assertEquals("2000", result.getData().getEdges().get(0).getCursor());

    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService).findUserFeedWithCursor(eq(user), captor.capture());
    Assertions.assertEquals(Direction.NEXT, captor.getValue().getDirection());
    Assertions.assertEquals(2, captor.getValue().getLimit());
    Assertions.assertNull(captor.getValue().getCursor());
  }

  @Test
  public void should_build_page_info_when_paging_backward() {
    ArticleData article = articleAt("1", new DateTime(3000L));
    when(articleQueryService.findUserFeedWithCursor(eq(user), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(article), Direction.PREV, true));

    PageInfo pageInfo =
        articleDatafetcher.getFeed(null, null, 1, "4000", null).getData().getPageInfo();

    Assertions.assertEquals("3000", pageInfo.getStartCursor());
    Assertions.assertEquals("3000", pageInfo.getEndCursor());
    Assertions.assertFalse(pageInfo.getHasNextPage());
    Assertions.assertTrue(pageInfo.getHasPreviousPage());

    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService).findUserFeedWithCursor(eq(user), captor.capture());
    Assertions.assertEquals(Direction.PREV, captor.getValue().getDirection());
    Assertions.assertEquals(1, captor.getValue().getLimit());
    Assertions.assertEquals(4000L, captor.getValue().getCursor().getMillis());
  }

  @Test
  public void should_return_null_cursors_for_empty_page() {
    when(articleQueryService.findUserFeedWithCursor(eq(user), any()))
        .thenReturn(new CursorPager<>(new ArrayList<>(), Direction.NEXT, false));

    PageInfo pageInfo =
        articleDatafetcher.getFeed(10, null, null, null, null).getData().getPageInfo();

    Assertions.assertNull(pageInfo.getStartCursor());
    Assertions.assertNull(pageInfo.getEndCursor());
    Assertions.assertFalse(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
  }

  @Test
  public void should_query_feed_with_null_user_when_anonymous() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
    when(articleQueryService.findUserFeedWithCursor(eq(null), any()))
        .thenReturn(new CursorPager<>(new ArrayList<>(), Direction.NEXT, false));

    articleDatafetcher.getFeed(10, null, null, null, null);

    verify(articleQueryService).findUserFeedWithCursor(eq(null), any());
  }

  @Test
  public void should_reject_feed_without_first_or_last() {
    Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> articleDatafetcher.getFeed(null, null, null, null, null));
  }
}
