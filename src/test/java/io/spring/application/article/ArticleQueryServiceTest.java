package io.spring.application.article;

import io.spring.application.ArticleQueryService;
import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.DateTimeCursor;
import io.spring.application.Page;
import io.spring.application.data.ArticleData;
import io.spring.application.data.ArticleDataList;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.favorite.ArticleFavorite;
import io.spring.core.favorite.ArticleFavoriteRepository;
import io.spring.core.user.FollowRelation;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.repository.MyBatisArticleFavoriteRepository;
import io.spring.infrastructure.repository.MyBatisArticleRepository;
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
  ArticleQueryService.class,
  MyBatisUserRepository.class,
  MyBatisArticleRepository.class,
  MyBatisArticleFavoriteRepository.class
})
public class ArticleQueryServiceTest extends DbTestBase {
  @Autowired private ArticleQueryService queryService;

  @Autowired private ArticleRepository articleRepository;

  @Autowired private UserRepository userRepository;

  @Autowired private ArticleFavoriteRepository articleFavoriteRepository;

  private User user;
  private Article article;

  @BeforeEach
  public void setUp() {
    user = new User("aisensiy@gmail.com", "aisensiy", "123", "", "");
    userRepository.save(user);
    article =
        new Article(
            "test", "desc", "body", Arrays.asList("java", "spring"), user.getId(), new DateTime());
    articleRepository.save(article);
  }

  @Test
  public void should_fetch_article_success() {
    Optional<ArticleData> optional = queryService.findById(article.getId(), user);
    Assertions.assertTrue(optional.isPresent());

    ArticleData fetched = optional.get();
    Assertions.assertEquals(fetched.getFavoritesCount(), 0);
    Assertions.assertFalse(fetched.isFavorited());
    Assertions.assertNotNull(fetched.getCreatedAt());
    Assertions.assertNotNull(fetched.getUpdatedAt());
    Assertions.assertTrue(fetched.getTagList().contains("java"));
  }

  @Test
  public void should_get_article_with_right_favorite_and_favorite_count() {
    User anotherUser = new User("other@test.com", "other", "123", "", "");
    userRepository.save(anotherUser);
    articleFavoriteRepository.save(new ArticleFavorite(article.getId(), anotherUser.getId()));

    Optional<ArticleData> optional = queryService.findById(article.getId(), anotherUser);
    Assertions.assertTrue(optional.isPresent());

    ArticleData articleData = optional.get();
    Assertions.assertEquals(articleData.getFavoritesCount(), 1);
    Assertions.assertTrue(articleData.isFavorited());
  }

  @Test
  public void should_get_default_article_list() {
    Article anotherArticle =
        new Article(
            "new article",
            "desc",
            "body",
            Arrays.asList("test"),
            user.getId(),
            new DateTime().minusHours(1));
    articleRepository.save(anotherArticle);

    ArticleDataList recentArticles =
        queryService.findRecentArticles(null, null, null, new Page(), user);
    Assertions.assertEquals(recentArticles.getCount(), 2);
    Assertions.assertEquals(recentArticles.getArticleDatas().size(), 2);
    Assertions.assertEquals(recentArticles.getArticleDatas().get(0).getId(), article.getId());

    ArticleDataList nodata =
        queryService.findRecentArticles(null, null, null, new Page(2, 10), user);
    Assertions.assertEquals(nodata.getCount(), 2);
    Assertions.assertEquals(nodata.getArticleDatas().size(), 0);
  }

  @Test
  public void should_get_default_article_list_by_cursor() {
    Article anotherArticle =
        new Article(
            "new article",
            "desc",
            "body",
            Arrays.asList("test"),
            user.getId(),
            new DateTime().minusHours(1));
    articleRepository.save(anotherArticle);

    CursorPager<ArticleData> recentArticles =
        queryService.findRecentArticlesWithCursor(
            null, null, null, new CursorPageParameter<>(null, 20, Direction.NEXT), user);
    Assertions.assertEquals(recentArticles.getData().size(), 2);
    Assertions.assertEquals(recentArticles.getData().get(0).getId(), article.getId());

    CursorPager<ArticleData> nodata =
        queryService.findRecentArticlesWithCursor(
            null,
            null,
            null,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(recentArticles.getEndCursor().toString()), 20, Direction.NEXT),
            user);
    Assertions.assertEquals(nodata.getData().size(), 0);
    Assertions.assertEquals(nodata.getStartCursor(), null);

    CursorPager<ArticleData> prevArticles =
        queryService.findRecentArticlesWithCursor(
            null, null, null, new CursorPageParameter<>(null, 20, Direction.PREV), user);
    Assertions.assertEquals(prevArticles.getData().size(), 2);
  }

  @Test
  public void should_query_article_by_author() {
    User anotherUser = new User("other@email.com", "other", "123", "", "");
    userRepository.save(anotherUser);

    Article anotherArticle =
        new Article("new article", "desc", "body", Arrays.asList("test"), anotherUser.getId());
    articleRepository.save(anotherArticle);

    ArticleDataList recentArticles =
        queryService.findRecentArticles(null, user.getUsername(), null, new Page(), user);
    Assertions.assertEquals(recentArticles.getArticleDatas().size(), 1);
    Assertions.assertEquals(recentArticles.getCount(), 1);
  }

  @Test
  public void should_query_article_by_favorite() {
    User anotherUser = new User("other@email.com", "other", "123", "", "");
    userRepository.save(anotherUser);

    Article anotherArticle =
        new Article("new article", "desc", "body", Arrays.asList("test"), anotherUser.getId());
    articleRepository.save(anotherArticle);

    ArticleFavorite articleFavorite = new ArticleFavorite(article.getId(), anotherUser.getId());
    articleFavoriteRepository.save(articleFavorite);

    ArticleDataList recentArticles =
        queryService.findRecentArticles(
            null, null, anotherUser.getUsername(), new Page(), anotherUser);
    Assertions.assertEquals(recentArticles.getArticleDatas().size(), 1);
    Assertions.assertEquals(recentArticles.getCount(), 1);
    ArticleData articleData = recentArticles.getArticleDatas().get(0);
    Assertions.assertEquals(articleData.getId(), article.getId());
    Assertions.assertEquals(articleData.getFavoritesCount(), 1);
    Assertions.assertTrue(articleData.isFavorited());
  }

  @Test
  public void should_query_article_by_tag() {
    Article anotherArticle =
        new Article("new article", "desc", "body", Arrays.asList("test"), user.getId());
    articleRepository.save(anotherArticle);

    ArticleDataList recentArticles =
        queryService.findRecentArticles("spring", null, null, new Page(), user);
    Assertions.assertEquals(recentArticles.getArticleDatas().size(), 1);
    Assertions.assertEquals(recentArticles.getCount(), 1);
    Assertions.assertEquals(recentArticles.getArticleDatas().get(0).getId(), article.getId());

    ArticleDataList notag = queryService.findRecentArticles("notag", null, null, new Page(), user);
    Assertions.assertEquals(notag.getCount(), 0);
  }

  @Test
  public void should_show_following_if_user_followed_author() {
    User anotherUser = new User("other@email.com", "other", "123", "", "");
    userRepository.save(anotherUser);

    FollowRelation followRelation = new FollowRelation(anotherUser.getId(), user.getId());
    userRepository.saveRelation(followRelation);

    ArticleDataList recentArticles =
        queryService.findRecentArticles(null, null, null, new Page(), anotherUser);
    Assertions.assertEquals(recentArticles.getCount(), 1);
    ArticleData articleData = recentArticles.getArticleDatas().get(0);
    Assertions.assertTrue(articleData.getProfileData().isFollowing());
  }

  @Test
  public void should_get_user_feed() {
    User anotherUser = new User("other@email.com", "other", "123", "", "");
    userRepository.save(anotherUser);

    FollowRelation followRelation = new FollowRelation(anotherUser.getId(), user.getId());
    userRepository.saveRelation(followRelation);

    ArticleDataList userFeed = queryService.findUserFeed(user, new Page());
    Assertions.assertEquals(userFeed.getCount(), 0);

    ArticleDataList anotherUserFeed = queryService.findUserFeed(anotherUser, new Page());
    Assertions.assertEquals(anotherUserFeed.getCount(), 1);
    ArticleData articleData = anotherUserFeed.getArticleDatas().get(0);
    Assertions.assertTrue(articleData.getProfileData().isFollowing());

    ArticleDataList pastLastPage = queryService.findUserFeed(anotherUser, new Page(1, 10));
    Assertions.assertEquals(pastLastPage.getCount(), 1);
    Assertions.assertTrue(pastLastPage.getArticleDatas().isEmpty());
  }

  @Test
  public void should_return_tags_sorted_by_name() {
    Article sorted =
        new Article(
            "sorted",
            "desc",
            "body",
            Arrays.asList("spring", "alpha", "java"),
            user.getId(),
            new DateTime().plusHours(1));
    articleRepository.save(sorted);

    Assertions.assertEquals(
        Arrays.asList("alpha", "java", "spring"),
        queryService.findById(sorted.getId(), user).get().getTagList());
    Assertions.assertEquals(
        Arrays.asList("alpha", "java", "spring"),
        queryService.findBySlug(sorted.getSlug(), user).get().getTagList());

    User follower = new User("sorter@email.com", "sorter", "123", "", "");
    userRepository.save(follower);
    userRepository.saveRelation(new FollowRelation(follower.getId(), user.getId()));
    Assertions.assertEquals(
        Arrays.asList("alpha", "java", "spring"),
        queryService
            .findRecentArticles(null, null, null, new Page(0, 1), user)
            .getArticleDatas()
            .stream()
            .filter(data -> data.getId().equals(sorted.getId()))
            .findFirst()
            .get()
            .getTagList());
    Assertions.assertEquals(
        Arrays.asList("alpha", "java", "spring"),
        queryService.findUserFeed(follower, new Page(0, 1)).getArticleDatas().stream()
            .filter(data -> data.getId().equals(sorted.getId()))
            .findFirst()
            .get()
            .getTagList());
    Assertions.assertEquals(
        Arrays.asList("alpha", "java", "spring"),
        queryService
            .findUserFeedWithCursor(follower, new CursorPageParameter<>(null, 1, Direction.NEXT))
            .getData()
            .stream()
            .filter(data -> data.getId().equals(sorted.getId()))
            .findFirst()
            .get()
            .getTagList());
  }

  @Test
  public void should_page_cursor_feed_by_article_not_tag_rows() {
    User anotherUser = new User("other@email.com", "other", "123", "", "");
    userRepository.save(anotherUser);
    userRepository.saveRelation(new FollowRelation(anotherUser.getId(), user.getId()));
    Article older =
        new Article(
            "older",
            "desc",
            "body",
            Arrays.asList("go", "rust"),
            user.getId(),
            new DateTime().minusDays(1));
    articleRepository.save(older);

    CursorPager<ArticleData> first =
        queryService.findUserFeedWithCursor(
            anotherUser, new CursorPageParameter<>(null, 1, Direction.NEXT));
    Assertions.assertEquals(1, first.getData().size());
    Assertions.assertTrue(first.hasNext());
    Assertions.assertEquals(article.getId(), first.getData().get(0).getId());
    Assertions.assertEquals(2, first.getData().get(0).getTagList().size());

    CursorPager<ArticleData> last =
        queryService.findUserFeedWithCursor(
            anotherUser, new CursorPageParameter<>(null, 1, Direction.PREV));
    Assertions.assertEquals(1, last.getData().size());
    Assertions.assertTrue(last.hasPrevious());
    Assertions.assertEquals(older.getId(), last.getData().get(0).getId());
    Assertions.assertEquals(2, last.getData().get(0).getTagList().size());
  }

  @Test
  public void should_page_by_created_at_after_older_article_is_edited() {
    Article older =
        new Article(
            "older",
            "desc",
            "body",
            Arrays.asList("go"),
            user.getId(),
            new DateTime().minusHours(1));
    articleRepository.save(older);
    older.update("", "", "edited body", null);
    articleRepository.save(older);

    CursorPager<ArticleData> first =
        queryService.findRecentArticlesWithCursor(
            null, null, null, new CursorPageParameter<>(null, 1, Direction.NEXT), user);
    Assertions.assertEquals(article.getId(), first.getData().get(0).getId());
    Assertions.assertTrue(first.hasNext());

    CursorPager<ArticleData> second =
        queryService.findRecentArticlesWithCursor(
            null,
            null,
            null,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(first.getEndCursor().toString()), 1, Direction.NEXT),
            user);
    Assertions.assertEquals(1, second.getData().size());
    Assertions.assertEquals(older.getId(), second.getData().get(0).getId());
    Assertions.assertFalse(second.hasNext());

    CursorPager<ArticleData> third =
        queryService.findRecentArticlesWithCursor(
            null,
            null,
            null,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(second.getEndCursor().toString()), 1, Direction.NEXT),
            user);
    Assertions.assertTrue(third.getData().isEmpty());
  }

  @Test
  public void should_page_feed_by_created_at_after_older_article_is_edited() {
    User follower = new User("follower@email.com", "follower", "123", "", "");
    userRepository.save(follower);
    userRepository.saveRelation(new FollowRelation(follower.getId(), user.getId()));
    Article older =
        new Article(
            "older",
            "desc",
            "body",
            Arrays.asList("go"),
            user.getId(),
            new DateTime().minusHours(1));
    articleRepository.save(older);
    older.update("", "", "edited body", null);
    articleRepository.save(older);

    CursorPager<ArticleData> first =
        queryService.findUserFeedWithCursor(
            follower, new CursorPageParameter<>(null, 1, Direction.NEXT));
    Assertions.assertEquals(article.getId(), first.getData().get(0).getId());
    Assertions.assertTrue(first.hasNext());

    CursorPager<ArticleData> second =
        queryService.findUserFeedWithCursor(
            follower,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(first.getEndCursor().toString()), 1, Direction.NEXT));
    Assertions.assertEquals(1, second.getData().size());
    Assertions.assertEquals(older.getId(), second.getData().get(0).getId());
    Assertions.assertFalse(second.hasNext());

    Article newest =
        new Article(
            "newest",
            "desc",
            "body",
            Arrays.asList("go"),
            user.getId(),
            new DateTime().plusHours(1));
    articleRepository.save(newest);

    CursorPager<ArticleData> back =
        queryService.findUserFeedWithCursor(
            follower,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(second.getStartCursor().toString()), 1, Direction.PREV));
    Assertions.assertEquals(1, back.getData().size());
    Assertions.assertEquals(article.getId(), back.getData().get(0).getId());
    Assertions.assertTrue(back.hasPrevious());

    CursorPager<ArticleData> backAll =
        queryService.findUserFeedWithCursor(
            follower,
            new CursorPageParameter<DateTime>(
                DateTimeCursor.parse(second.getStartCursor().toString()), 2, Direction.PREV));
    Assertions.assertEquals(2, backAll.getData().size());
    Assertions.assertEquals(newest.getId(), backAll.getData().get(0).getId());
    Assertions.assertEquals(article.getId(), backAll.getData().get(1).getId());
    Assertions.assertFalse(backAll.hasPrevious());
  }
}
