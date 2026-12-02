package io.spring.graphql;

import static io.spring.TestHelper.articleDataFixture;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.netflix.graphql.dgs.DgsDataFetchingEnvironment;
import io.spring.application.CommentQueryService;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.data.ArticleData;
import io.spring.application.data.CommentData;
import io.spring.application.data.ProfileData;
import io.spring.core.user.User;
import io.spring.graphql.types.Article;
import io.spring.graphql.types.CommentsConnection;
import io.spring.graphql.types.PageInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

public class CommentDatafetcherTest {
  private CommentQueryService commentQueryService;
  private CommentDatafetcher commentDatafetcher;
  private DgsDataFetchingEnvironment dfe;
  private ArticleData articleData;
  private ProfileData profileData;

  @BeforeEach
  public void setUp() {
    commentQueryService = mock(CommentQueryService.class);
    commentDatafetcher = new CommentDatafetcher(commentQueryService);
    User user = new User("john@jacob.com", "johnjacob", "123", "", "");
    profileData =
        new ProfileData(user.getId(), user.getUsername(), user.getBio(), user.getImage(), false);
    articleData = articleDataFixture("1", user);

    Map<String, ArticleData> localContext = new HashMap<>();
    localContext.put(articleData.getSlug(), articleData);
    dfe = mock(DgsDataFetchingEnvironment.class);
    when(dfe.getSource()).thenReturn(Article.newBuilder().slug(articleData.getSlug()).build());
    when(dfe.getLocalContext()).thenReturn(localContext);

    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private CommentData commentAt(String id, long createdAt) {
    DateTime time = new DateTime(createdAt);
    return new CommentData(id, "body " + id, articleData.getId(), time, time, profileData);
  }

  @Test
  public void should_build_page_info_from_comment_cursor_pager() {
    when(commentQueryService.findByArticleIdWithCursor(eq(articleData.getId()), eq(null), any()))
        .thenReturn(
            new CursorPager<>(
                Arrays.asList(commentAt("a", 5000L), commentAt("b", 6000L)), Direction.NEXT, true));

    CommentsConnection connection =
        commentDatafetcher.articleComments(2, null, null, null, dfe).getData();

    PageInfo pageInfo = connection.getPageInfo();
    Assertions.assertEquals("5000", pageInfo.getStartCursor());
    Assertions.assertEquals("6000", pageInfo.getEndCursor());
    Assertions.assertTrue(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
    Assertions.assertEquals(2, connection.getEdges().size());
    Assertions.assertEquals("a", connection.getEdges().get(0).getNode().getId());
  }

  @Test
  public void should_set_has_previous_page_when_paging_backward() {
    when(commentQueryService.findByArticleIdWithCursor(eq(articleData.getId()), eq(null), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(commentAt("a", 5000L)), Direction.PREV, true));

    PageInfo pageInfo =
        commentDatafetcher.articleComments(null, null, 1, "7000", dfe).getData().getPageInfo();

    Assertions.assertTrue(pageInfo.getHasPreviousPage());
    Assertions.assertFalse(pageInfo.getHasNextPage());

    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(commentQueryService)
        .findByArticleIdWithCursor(eq(articleData.getId()), eq(null), captor.capture());
    Assertions.assertEquals(Direction.PREV, captor.getValue().getDirection());
    Assertions.assertEquals(1, captor.getValue().getLimit());
    Assertions.assertEquals(7000L, captor.getValue().getCursor().getMillis());
  }

  @Test
  public void should_return_null_cursors_for_empty_comment_page() {
    when(commentQueryService.findByArticleIdWithCursor(eq(articleData.getId()), eq(null), any()))
        .thenReturn(new CursorPager<>(new ArrayList<>(), Direction.NEXT, false));

    PageInfo pageInfo =
        commentDatafetcher.articleComments(10, null, null, null, dfe).getData().getPageInfo();

    Assertions.assertNull(pageInfo.getStartCursor());
    Assertions.assertNull(pageInfo.getEndCursor());
    Assertions.assertFalse(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
  }
}
