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
import static org.mockito.Mockito.when;

import com.netflix.graphql.dgs.DgsQueryExecutor;
import com.netflix.graphql.dgs.autoconfig.DgsAutoConfiguration;
import graphql.ExecutionResult;
import io.spring.application.ArticleQueryService;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.TagsQueryService;
import io.spring.application.data.ArticleData;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Collections;
import java.util.List;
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
    classes = {DgsAutoConfiguration.class, ArticleDatafetcher.class, TagDatafetcher.class})
public class ArticleDatafetcherTest {
  private static final String PAGE_INFO =
      "pageInfo { startCursor endCursor hasNextPage hasPreviousPage }";

  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @MockBean private ArticleQueryService articleQueryService;

  @MockBean private UserRepository userRepository;

  @MockBean private TagsQueryService tagsQueryService;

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
    ArticleData first = articleDataFixture("1", user);
    ArticleData second = articleDataFixture("2", user);
    when(articleQueryService.findRecentArticlesWithCursor(
            eq(null), eq(null), eq(null), any(), eq(null)))
        .thenReturn(new CursorPager<>(asList(first, second), Direction.NEXT, true));

    String query =
        "{ articles(first: 2) { edges { cursor node { slug title } } " + PAGE_INFO + " } }";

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
  }

  @Test
  public void should_map_backward_page_info_and_pass_before_cursor() {
    DateTime before = new DateTime().withMillis(1600000000000L);
    when(articleQueryService.findRecentArticlesWithCursor(
            eq("java"), eq(null), eq(null), any(), eq(null)))
        .thenReturn(
            new CursorPager<>(asList(articleDataFixture("1", user)), Direction.PREV, true));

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

    assertFalse(result.getErrors().isEmpty());
  }

  @Test
  public void should_query_tags() {
    when(tagsQueryService.allTags()).thenReturn(asList("java", "spring"));

    List<String> tags = dgsQueryExecutor.executeAndExtractJsonPath("{ tags }", "data.tags");

    assertEquals(asList("java", "spring"), tags);
  }
}
