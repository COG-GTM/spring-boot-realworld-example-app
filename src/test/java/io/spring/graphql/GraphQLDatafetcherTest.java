package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jayway.jsonpath.DocumentContext;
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
import io.spring.core.user.UserRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
public class GraphQLDatafetcherTest {
  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @MockBean private ArticleQueryService articleQueryService;

  @MockBean private CommentQueryService commentQueryService;

  @MockBean private TagsQueryService tagsQueryService;

  @MockBean private UserRepository userRepository;

  private ProfileData profileData;

  @BeforeEach
  public void setUp() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
    profileData = new ProfileData("author-id", "author", "bio", "image", false);
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private ArticleData article(String slug, DateTime time) {
    return new ArticleData(
        slug + "-id",
        slug,
        "title " + slug,
        "desc",
        "body",
        false,
        0,
        time,
        time,
        Arrays.asList("java", "spring"),
        profileData);
  }

  @Test
  public void should_map_articles_page_info_for_forward_pagination() {
    DateTime first = new DateTime(2026, 1, 2, 0, 0);
    DateTime second = new DateTime(2026, 1, 1, 0, 0);
    DateTime after = new DateTime(2026, 1, 3, 0, 0);
    when(articleQueryService.findRecentArticlesWithCursor(
            eq("java"), eq("author"), isNull(), any(), isNull()))
        .thenReturn(
            new CursorPager<>(
                Arrays.asList(article("a", first), article("b", second)), Direction.NEXT, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(first: 2, after: \""
                + after.getMillis()
                + "\", withTag: \"java\", authoredBy: \"author\") {"
                + " edges { cursor node { slug title tagList } }"
                + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } }");

    assertNull(context.read("errors"));
    assertEquals(
        String.valueOf(first.getMillis()), context.read("data.articles.pageInfo.startCursor"));
    assertEquals(
        String.valueOf(second.getMillis()), context.read("data.articles.pageInfo.endCursor"));
    assertEquals(true, context.read("data.articles.pageInfo.hasNextPage"));
    assertEquals(false, context.read("data.articles.pageInfo.hasPreviousPage"));
    assertEquals(2, context.<List<Object>>read("data.articles.edges").size());
    assertEquals(String.valueOf(first.getMillis()), context.read("data.articles.edges[0].cursor"));
    assertEquals("a", context.read("data.articles.edges[0].node.slug"));
    assertEquals(
        Arrays.asList("java", "spring"), context.read("data.articles.edges[0].node.tagList"));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService)
        .findRecentArticlesWithCursor(
            eq("java"), eq("author"), isNull(), captor.capture(), isNull());
    assertEquals(2, captor.getValue().getLimit());
    assertTrue(captor.getValue().isNext());
    assertEquals(after.getMillis(), captor.getValue().getCursor().getMillis());
  }

  @Test
  public void should_map_articles_page_info_for_backward_pagination() {
    DateTime time = new DateTime(2026, 1, 1, 0, 0);
    DateTime before = new DateTime(2026, 2, 1, 0, 0);
    when(articleQueryService.findRecentArticlesWithCursor(
            isNull(), isNull(), isNull(), any(), isNull()))
        .thenReturn(
            new CursorPager<>(Collections.singletonList(article("a", time)), Direction.PREV, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(last: 1, before: \""
                + before.getMillis()
                + "\") { pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } }");

    assertNull(context.read("errors"));
    assertEquals(
        String.valueOf(time.getMillis()), context.read("data.articles.pageInfo.startCursor"));
    assertEquals(
        String.valueOf(time.getMillis()), context.read("data.articles.pageInfo.endCursor"));
    assertEquals(false, context.read("data.articles.pageInfo.hasNextPage"));
    assertEquals(true, context.read("data.articles.pageInfo.hasPreviousPage"));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<CursorPageParameter<DateTime>> captor =
        ArgumentCaptor.forClass(CursorPageParameter.class);
    verify(articleQueryService)
        .findRecentArticlesWithCursor(isNull(), isNull(), isNull(), captor.capture(), isNull());
    assertFalse(captor.getValue().isNext());
    assertEquals(before.getMillis(), captor.getValue().getCursor().getMillis());
  }

  @Test
  public void should_return_null_cursors_for_empty_articles_page() {
    when(articleQueryService.findRecentArticlesWithCursor(any(), any(), any(), any(), any()))
        .thenReturn(new CursorPager<>(Collections.emptyList(), Direction.NEXT, false));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(first: 10) { edges { cursor }"
                + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } }");

    assertNull(context.read("errors"));
    assertTrue(context.<List<Object>>read("data.articles.edges").isEmpty());
    assertNull(context.read("data.articles.pageInfo.startCursor"));
    assertNull(context.read("data.articles.pageInfo.endCursor"));
    assertEquals(false, context.read("data.articles.pageInfo.hasNextPage"));
    assertEquals(false, context.read("data.articles.pageInfo.hasPreviousPage"));
  }

  @Test
  public void should_fail_articles_query_without_first_or_last() {
    ExecutionResult result = dgsQueryExecutor.execute("{ articles { pageInfo { hasNextPage } } }");

    assertEquals(1, result.getErrors().size());
    assertTrue(
        result.getErrors().get(0).getMessage().contains("IllegalArgumentException"),
        result.getErrors().get(0).getMessage());
    assertNull(result.<Map<String, Object>>getData().get("articles"));
  }

  @Test
  public void should_map_article_comments_page_info() {
    DateTime time = new DateTime(2026, 1, 1, 0, 0);
    ArticleData articleData = article("a", time);
    when(articleQueryService.findBySlug(eq("a"), isNull())).thenReturn(Optional.of(articleData));
    DateTime newer = new DateTime(2026, 1, 3, 0, 0);
    DateTime older = new DateTime(2026, 1, 2, 0, 0);
    DateTime before = new DateTime(2026, 1, 4, 0, 0);
    CommentData c1 = new CommentData("c1", "nice", articleData.getId(), newer, newer, profileData);
    CommentData c2 = new CommentData("c2", "ok", articleData.getId(), older, older, profileData);
    when(commentQueryService.findByArticleIdWithCursor(eq(articleData.getId()), isNull(), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(c1, c2), Direction.PREV, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ article(slug: \"a\") { slug comments(last: 2, before: \""
                + before.getMillis()
                + "\") {"
                + " edges { cursor node { id body } }"
                + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } } }");

    assertNull(context.read("errors"));
    assertEquals("a", context.read("data.article.slug"));
    assertEquals(2, context.<List<Object>>read("data.article.comments.edges").size());
    assertEquals(
        String.valueOf(newer.getMillis()), context.read("data.article.comments.edges[0].cursor"));
    assertEquals("c1", context.read("data.article.comments.edges[0].node.id"));
    assertEquals("nice", context.read("data.article.comments.edges[0].node.body"));
    assertEquals("c2", context.read("data.article.comments.edges[1].node.id"));
    assertEquals(
        String.valueOf(newer.getMillis()),
        context.read("data.article.comments.pageInfo.startCursor"));
    assertEquals(
        String.valueOf(older.getMillis()),
        context.read("data.article.comments.pageInfo.endCursor"));
    assertEquals(false, context.read("data.article.comments.pageInfo.hasNextPage"));
    assertEquals(true, context.read("data.article.comments.pageInfo.hasPreviousPage"));
  }

  @Test
  public void should_query_tags() {
    when(tagsQueryService.allTags()).thenReturn(Arrays.asList("java", "spring"));

    List<String> tags = dgsQueryExecutor.executeAndExtractJsonPath("{ tags }", "data.tags");

    assertEquals(Arrays.asList("java", "spring"), tags);
  }
}
