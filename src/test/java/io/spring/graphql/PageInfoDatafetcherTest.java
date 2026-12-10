package io.spring.graphql;

import static io.spring.TestHelper.articleDataFixture;
import static java.util.Arrays.asList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jayway.jsonpath.DocumentContext;
import com.netflix.graphql.dgs.DgsQueryExecutor;
import com.netflix.graphql.dgs.autoconfig.DgsAutoConfiguration;
import graphql.ExecutionResult;
import io.spring.application.ArticleQueryService;
import io.spring.application.CommentQueryService;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.data.ArticleData;
import io.spring.application.data.CommentData;
import io.spring.application.data.ProfileData;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.graphql.exception.GraphQLCustomizeExceptionHandler;
import java.util.Collections;
import java.util.Optional;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
      GraphQLCustomizeExceptionHandler.class
    })
public class PageInfoDatafetcherTest {
  private static final String PAGE_INFO =
      "pageInfo { startCursor endCursor hasNextPage hasPreviousPage }";

  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @MockBean private ArticleQueryService articleQueryService;
  @MockBean private CommentQueryService commentQueryService;
  @MockBean private UserRepository userRepository;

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
  public void should_build_article_page_info_for_forward_page() {
    ArticleData first = articleDataFixture("1", user);
    ArticleData second = articleDataFixture("2", user);
    second.setCreatedAt(first.getCreatedAt().minusDays(1));
    when(articleQueryService.findRecentArticlesWithCursor(any(), any(), any(), any(), any()))
        .thenReturn(new CursorPager<>(asList(first, second), Direction.NEXT, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(first: 2) { " + PAGE_INFO + " edges { cursor node { slug } } } }");

    Assertions.assertEquals(
        first.getCursor().toString(), context.read("data.articles.pageInfo.startCursor"));
    Assertions.assertEquals(
        second.getCursor().toString(), context.read("data.articles.pageInfo.endCursor"));
    Assertions.assertTrue(context.<Boolean>read("data.articles.pageInfo.hasNextPage"));
    Assertions.assertFalse(context.<Boolean>read("data.articles.pageInfo.hasPreviousPage"));
    Assertions.assertEquals("title-1", context.read("data.articles.edges[0].node.slug"));
    Assertions.assertEquals(
        second.getCursor().toString(), context.read("data.articles.edges[1].cursor"));
  }

  @Test
  public void should_build_article_page_info_for_backward_page() {
    ArticleData article = articleDataFixture("1", user);
    when(articleQueryService.findRecentArticlesWithCursor(any(), any(), any(), any(), any()))
        .thenReturn(new CursorPager<>(asList(article), Direction.PREV, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(last: 1, before: \""
                + new DateTime().getMillis()
                + "\") { "
                + PAGE_INFO
                + " } }");

    Assertions.assertFalse(context.<Boolean>read("data.articles.pageInfo.hasNextPage"));
    Assertions.assertTrue(context.<Boolean>read("data.articles.pageInfo.hasPreviousPage"));
    Assertions.assertEquals(
        article.getCursor().toString(), context.read("data.articles.pageInfo.startCursor"));
  }

  @Test
  public void should_return_null_cursors_for_empty_article_page() {
    when(articleQueryService.findRecentArticlesWithCursor(any(), any(), any(), any(), any()))
        .thenReturn(new CursorPager<>(Collections.emptyList(), Direction.NEXT, false));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ articles(first: 10) { " + PAGE_INFO + " edges { cursor } } }");

    Assertions.assertNull(context.read("data.articles.pageInfo.startCursor"));
    Assertions.assertNull(context.read("data.articles.pageInfo.endCursor"));
    Assertions.assertFalse(context.<Boolean>read("data.articles.pageInfo.hasNextPage"));
    Assertions.assertFalse(context.<Boolean>read("data.articles.pageInfo.hasPreviousPage"));
  }

  @Test
  public void should_return_error_when_neither_first_nor_last_given() {
    ExecutionResult result = dgsQueryExecutor.execute("{ articles { " + PAGE_INFO + " } }");

    Assertions.assertFalse(result.getErrors().isEmpty());
    Assertions.assertEquals("INTERNAL", result.getErrors().get(0).getExtensions().get("errorType"));
    verifyNoInteractions(articleQueryService);
  }

  @Test
  public void should_build_comment_page_info() {
    ArticleData article = articleDataFixture("1", user);
    DateTime now = new DateTime();
    CommentData comment =
        new CommentData(
            "comment-1",
            "nice post",
            article.getId(),
            now,
            now,
            new ProfileData(user.getId(), user.getUsername(), "", "", false));
    when(articleQueryService.findBySlug(eq("title-1"), any())).thenReturn(Optional.of(article));
    when(commentQueryService.findByArticleIdWithCursor(eq(article.getId()), any(), any()))
        .thenReturn(new CursorPager<>(asList(comment), Direction.NEXT, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ article(slug: \"title-1\") { comments(first: 1) { "
                + PAGE_INFO
                + " edges { cursor node { id body } } } } }");

    String cursor = comment.getCursor().toString();
    Assertions.assertEquals(cursor, context.read("data.article.comments.pageInfo.startCursor"));
    Assertions.assertEquals(cursor, context.read("data.article.comments.pageInfo.endCursor"));
    Assertions.assertTrue(context.<Boolean>read("data.article.comments.pageInfo.hasNextPage"));
    Assertions.assertFalse(context.<Boolean>read("data.article.comments.pageInfo.hasPreviousPage"));
    Assertions.assertEquals("comment-1", context.read("data.article.comments.edges[0].node.id"));
  }

  @Test
  public void should_build_comment_page_info_for_backward_page() {
    ArticleData article = articleDataFixture("1", user);
    DateTime now = new DateTime();
    CommentData comment =
        new CommentData(
            "comment-1",
            "nice post",
            article.getId(),
            now,
            now,
            new ProfileData(user.getId(), user.getUsername(), "", "", false));
    when(articleQueryService.findBySlug(eq("title-1"), any())).thenReturn(Optional.of(article));
    when(commentQueryService.findByArticleIdWithCursor(eq(article.getId()), any(), any()))
        .thenReturn(new CursorPager<>(asList(comment), Direction.PREV, true));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ article(slug: \"title-1\") { comments(last: 1, before: \""
                + new DateTime().getMillis()
                + "\") { "
                + PAGE_INFO
                + " } } }");

    Assertions.assertFalse(context.<Boolean>read("data.article.comments.pageInfo.hasNextPage"));
    Assertions.assertTrue(context.<Boolean>read("data.article.comments.pageInfo.hasPreviousPage"));
  }

  @Test
  public void should_return_null_cursors_for_empty_comment_page() {
    ArticleData article = articleDataFixture("1", user);
    when(articleQueryService.findBySlug(eq("title-1"), any())).thenReturn(Optional.of(article));
    when(commentQueryService.findByArticleIdWithCursor(eq(article.getId()), any(), any()))
        .thenReturn(new CursorPager<>(Collections.emptyList(), Direction.PREV, false));

    DocumentContext context =
        dgsQueryExecutor.executeAndGetDocumentContext(
            "{ article(slug: \"title-1\") { comments(last: 5) { " + PAGE_INFO + " } } }");

    Assertions.assertNull(context.read("data.article.comments.pageInfo.startCursor"));
    Assertions.assertNull(context.read("data.article.comments.pageInfo.endCursor"));
    Assertions.assertFalse(context.<Boolean>read("data.article.comments.pageInfo.hasNextPage"));
    Assertions.assertFalse(context.<Boolean>read("data.article.comments.pageInfo.hasPreviousPage"));
  }
}
