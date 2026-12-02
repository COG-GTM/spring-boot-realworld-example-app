package io.spring.graphql;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.spring.application.ArticleQueryService;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.data.ArticleData;
import io.spring.application.data.ProfileData;
import io.spring.core.user.UserRepository;
import io.spring.graphql.types.PageInfo;
import java.util.Arrays;
import java.util.Collections;
import org.joda.time.DateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

public class ArticleDatafetcherPageInfoTest {

  private final ArticleQueryService articleQueryService = mock(ArticleQueryService.class);
  private final ArticleDatafetcher datafetcher =
      new ArticleDatafetcher(articleQueryService, mock(UserRepository.class));

  @BeforeEach
  public void setUp() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_build_page_info_with_string_cursors_and_flags() {
    ArticleData newer = article("1", new DateTime(2000L));
    ArticleData older = article("2", new DateTime(1000L));
    when(articleQueryService.findUserFeedWithCursor(any(), any()))
        .thenReturn(new CursorPager<>(Arrays.asList(newer, older), Direction.NEXT, true));

    PageInfo pageInfo = datafetcher.getFeed(2, null, null, null, null).getData().getPageInfo();

    Assertions.assertEquals(newer.getCursor().toString(), pageInfo.getStartCursor());
    Assertions.assertEquals(older.getCursor().toString(), pageInfo.getEndCursor());
    Assertions.assertTrue(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
  }

  @Test
  public void should_build_page_info_with_null_cursors_for_empty_page() {
    when(articleQueryService.findUserFeedWithCursor(any(), any()))
        .thenReturn(new CursorPager<>(Collections.emptyList(), Direction.PREV, false));

    PageInfo pageInfo = datafetcher.getFeed(null, null, 2, null, null).getData().getPageInfo();

    Assertions.assertNull(pageInfo.getStartCursor());
    Assertions.assertNull(pageInfo.getEndCursor());
    Assertions.assertFalse(pageInfo.getHasNextPage());
    Assertions.assertFalse(pageInfo.getHasPreviousPage());
  }

  private static ArticleData article(String id, DateTime time) {
    return new ArticleData(
        id,
        "slug-" + id,
        "title",
        "desc",
        "body",
        false,
        0,
        time,
        time,
        Collections.emptyList(),
        new ProfileData("u", "user", "", "", false));
  }
}
