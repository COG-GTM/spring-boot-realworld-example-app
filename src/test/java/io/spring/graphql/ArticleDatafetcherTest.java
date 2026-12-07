package io.spring.graphql;

import static io.spring.TestHelper.articleDataFixture;
import static java.util.Arrays.asList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.netflix.graphql.dgs.DgsQueryExecutor;
import com.netflix.graphql.dgs.autoconfig.DgsAutoConfiguration;
import graphql.ExecutionResult;
import io.spring.application.ArticleQueryService;
import io.spring.application.CommentQueryService;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.TagsQueryService;
import io.spring.application.data.ArticleData;
import io.spring.application.data.CommentData;
import io.spring.application.data.ProfileData;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

@SpringBootTest(
    classes = {
      DgsAutoConfiguration.class,
      ArticleDatafetcher.class,
      CommentDatafetcher.class,
      TagDatafetcher.class
    })
public class ArticleDatafetcherTest {
  private static final String PAGE_INFO =
      "pageInfo { startCursor endCursor hasNextPage hasPreviousPage }";

  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @MockBean private ArticleQueryService articleQueryService;

  @MockBean private UserRepository userRepository;

  @MockBean private TagsQueryService tagsQueryService;

  @MockBean private CommentQueryService commentQueryService;

  private User user;

  @BeforeEach
  public void setUp() {
    user = new User("john@jacob.com", "johnjacob", "123", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_map_forward_page_info_and_edges() {
    DateTime after = new DateTime().withMillis(1600000000000L);
    ArticleData first = articleDataFixture("1", user);
    first.setUpdatedAt(after.minusSeconds(10));
    ArticleData second = articleDataFixture("2", user);
    second.setUpdatedAt(after.minusSeconds(20));
    when(articleQueryService.findRecentArticlesWithCursor(
            eq(null), eq(null), eq(null), any(), eq(null)))
        .thenReturn(new CursorPager<>(asList(first, second), Direction.NEXT, true));

    String query =
        "{ articles(first: 2, after: \""
            + after.getMillis()
            + "\") { edges { cursor node { slug title } } "
            + PAGE_INFO
            + " } }";

    assertTrue(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.articles.pageInfo.hasNextPage"));
    assertFalse(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.articles.pageInfo.hasPreviousPage"));
    assertEquals(
        first.getCursor().toString(),
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.articles.pageInfo.startCursor"));
    assertEquals(
        second.getCursor().toString(),
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.articles.pageInfo.endCursor"));
    List<String> slugs =
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.articles.edges[*].node.slug");
    assertEquals(asList(first.getSlug(), second.getSlug()), slugs);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService, atLeastOnce())
        .findRecentArticlesWithCursor(eq(null), eq(null), eq(null), captor.capture(), eq(null));
    CursorPageParameter<DateTime> page = captor.getValue();
    assertEquals(Direction.NEXT, page.getDirection());
    assertEquals(2, page.getLimit());
    assertEquals(after.getMillis(), page.getCursor().getMillis());
  }

  @Test
  public void should_map_backward_page_info_and_pass_before_cursor() {
    DateTime before = new DateTime().withMillis(1600000000000L);
    when(articleQueryService.findRecentArticlesWithCursor(
            eq("java"), eq(null), eq(null), any(), eq(null)))
        .thenReturn(new CursorPager<>(asList(articleDataFixture("1", user)), Direction.PREV, true));

    String query =
        "{ articles(last: 1, before: \""
            + before.getMillis()
            + "\", withTag: \"java\") { "
            + PAGE_INFO
            + " } }";

    assertTrue(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.articles.pageInfo.hasPreviousPage"));
    assertFalse(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.articles.pageInfo.hasNextPage"));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService, atLeastOnce())
        .findRecentArticlesWithCursor(eq("java"), eq(null), eq(null), captor.capture(), eq(null));
    CursorPageParameter<DateTime> page = captor.getValue();
    assertEquals(Direction.PREV, page.getDirection());
    assertEquals(1, page.getLimit());
    assertEquals(before.getMillis(), page.getCursor().getMillis());
  }

  @Test
  public void should_return_null_cursors_for_empty_page() {
    when(articleQueryService.findRecentArticlesWithCursor(any(), any(), any(), any(), any()))
        .thenReturn(new CursorPager<>(Collections.emptyList(), Direction.NEXT, false));

    ExecutionResult result =
        dgsQueryExecutor.execute("{ articles(first: 5) { edges { cursor } " + PAGE_INFO + " } }");

    assertTrue(result.getErrors().isEmpty());
    String query = "{ articles(first: 5) { " + PAGE_INFO + " } }";
    assertNull(
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.articles.pageInfo.startCursor"));
    assertNull(
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.articles.pageInfo.endCursor"));
    assertFalse(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.articles.pageInfo.hasNextPage"));
  }

  @Test
  public void should_return_error_without_first_or_last() {
    ExecutionResult result = dgsQueryExecutor.execute("{ articles { " + PAGE_INFO + " } }");

    assertEquals(1, result.getErrors().size());
    assertTrue(result.getErrors().get(0).getMessage().contains("IllegalArgumentException"));
    verifyNoInteractions(articleQueryService);
  }

  @Test
  public void should_query_tags() {
    when(tagsQueryService.allTags()).thenReturn(asList("java", "spring"));

    List<String> tags = dgsQueryExecutor.executeAndExtractJsonPath("{ tags }", "data.tags");

    assertEquals(asList("java", "spring"), tags);
  }

  @Test
  public void should_map_article_comments_page_info() {
    ArticleData article = articleDataFixture("1", user);
    DateTime now = new DateTime().withMillis(1600000000000L);
    ProfileData profile = new ProfileData(user.getId(), user.getUsername(), "", "", false);
    CommentData newer = new CommentData("c1", "newer", article.getId(), now, now, profile);
    CommentData older =
        new CommentData(
            "c2", "older", article.getId(), now.minusSeconds(5), now.minusSeconds(5), profile);
    when(articleQueryService.findBySlug(eq(article.getSlug()), eq(null)))
        .thenReturn(Optional.of(article));
    when(commentQueryService.findByArticleIdWithCursor(eq(article.getId()), eq(null), any()))
        .thenReturn(new CursorPager<>(asList(newer, older), Direction.NEXT, true));

    String query =
        "{ article(slug: \""
            + article.getSlug()
            + "\") { comments(first: 2) { edges { cursor node { id } } "
            + PAGE_INFO
            + " } } }";

    assertTrue(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.article.comments.pageInfo.hasNextPage"));
    assertFalse(
        dgsQueryExecutor.<Boolean>executeAndExtractJsonPath(
            query, "data.article.comments.pageInfo.hasPreviousPage"));
    assertEquals(
        newer.getCursor().toString(),
        dgsQueryExecutor.executeAndExtractJsonPath(
            query, "data.article.comments.pageInfo.startCursor"));
    assertEquals(
        older.getCursor().toString(),
        dgsQueryExecutor.executeAndExtractJsonPath(
            query, "data.article.comments.pageInfo.endCursor"));
    List<String> ids =
        dgsQueryExecutor.executeAndExtractJsonPath(query, "data.article.comments.edges[*].node.id");
    assertEquals(asList("c1", "c2"), ids);
  }
}
