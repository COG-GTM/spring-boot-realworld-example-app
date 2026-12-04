package io.spring.infrastructure.article;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.article.Tag;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.DbTestBase;
import io.spring.infrastructure.mybatis.readservice.TagReadService;
import io.spring.infrastructure.repository.MyBatisArticleRepository;
import io.spring.infrastructure.repository.MyBatisUserRepository;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import({MyBatisArticleRepository.class, MyBatisUserRepository.class})
public class MyBatisArticleRepositoryTest extends DbTestBase {
  @Autowired private ArticleRepository articleRepository;

  @Autowired private UserRepository userRepository;

  @Autowired private TagReadService tagReadService;

  @Autowired private DataSource dataSource;

  private Article article;

  @BeforeEach
  public void setUp() {
    User user = new User("aisensiy@gmail.com", "aisensiy", "123", "bio", "default");
    userRepository.save(user);
    article = new Article("test", "desc", "body", Arrays.asList("java", "spring"), user.getId());
  }

  @Test
  public void should_create_and_fetch_article_success() {
    articleRepository.save(article);
    Optional<Article> optional = articleRepository.findById(article.getId());
    Assertions.assertTrue(optional.isPresent());
    Assertions.assertEquals(optional.get(), article);
    Assertions.assertTrue(optional.get().getTags().contains(new Tag("java")));
    Assertions.assertTrue(optional.get().getTags().contains(new Tag("spring")));
  }

  @Test
  public void should_update_and_fetch_article_success() {
    articleRepository.save(article);

    String newTitle = "new test 2";
    article.update(newTitle, "", "", null);
    articleRepository.save(article);
    System.out.println(article.getSlug());
    Optional<Article> optional = articleRepository.findBySlug(article.getSlug());
    Assertions.assertTrue(optional.isPresent());
    Article fetched = optional.get();
    Assertions.assertEquals(fetched.getTitle(), newTitle);
    Assertions.assertNotEquals(fetched.getBody(), "");
  }

  @Test
  public void should_delete_article() {
    articleRepository.save(article);

    articleRepository.remove(article);
    Assertions.assertFalse(articleRepository.findById(article.getId()).isPresent());
  }

  @Test
  public void should_replace_tags_on_update() {
    articleRepository.save(article);

    article.update("", "", "", Arrays.asList("go", "rust"));
    articleRepository.save(article);

    Article fetched = articleRepository.findById(article.getId()).get();
    Assertions.assertEquals(
        Arrays.asList("go", "rust"),
        fetched.getTags().stream().map(Tag::getName).sorted().collect(Collectors.toList()));
  }

  @Test
  public void should_keep_tags_on_update_without_tag_list() {
    articleRepository.save(article);

    article.update("another title", "", "", null);
    articleRepository.save(article);

    Article fetched = articleRepository.findById(article.getId()).get();
    Assertions.assertEquals(
        Arrays.asList("java", "spring"),
        fetched.getTags().stream().map(Tag::getName).sorted().collect(Collectors.toList()));
  }

  @Test
  public void should_clear_tags_on_update_with_empty_tag_list() {
    articleRepository.save(article);

    article.update("", "", "", Arrays.asList());
    articleRepository.save(article);

    Assertions.assertTrue(articleRepository.findById(article.getId()).get().getTags().isEmpty());
  }

  @Test
  public void should_persist_updated_at_on_update() {
    DateTime createdAt = new DateTime().minusDays(1);
    Article old =
        new Article("old", "desc", "body", Arrays.asList("java"), article.getUserId(), createdAt);
    articleRepository.save(old);

    old.update("", "", "new body", null);
    articleRepository.save(old);

    Article fetched = articleRepository.findById(old.getId()).get();
    Assertions.assertTrue(fetched.getUpdatedAt().isAfter(createdAt));
    Assertions.assertEquals(createdAt.getMillis(), fetched.getCreatedAt().getMillis());
  }

  @Test
  public void should_remove_tags_no_longer_used_by_any_article() {
    articleRepository.save(article);
    Article sharing =
        new Article("sharing", "desc", "body", Arrays.asList("java"), article.getUserId());
    articleRepository.save(sharing);

    article.update("", "", "", Arrays.asList("go"));
    articleRepository.save(article);

    Assertions.assertEquals(
        Arrays.asList("go", "java"),
        tagReadService.all().stream().sorted().collect(Collectors.toList()));
    Assertions.assertEquals(
        Arrays.asList("go"),
        articleRepository.findById(article.getId()).get().getTags().stream()
            .map(Tag::getName)
            .collect(Collectors.toList()));
  }

  @Test
  public void should_remove_unused_tags_when_article_is_deleted() {
    articleRepository.save(article);
    Article sharing =
        new Article("sharing", "desc", "body", Arrays.asList("java"), article.getUserId());
    articleRepository.save(sharing);

    articleRepository.remove(article);

    Assertions.assertEquals(Arrays.asList("java"), tagReadService.all());
    Assertions.assertEquals(
        0,
        new JdbcTemplate(dataSource)
            .queryForObject(
                "select count(*) from article_tags where article_id = ?",
                Integer.class,
                article.getId()));
  }
}
