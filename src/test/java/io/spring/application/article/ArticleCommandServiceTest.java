package io.spring.application.article;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.article.Tag;
import io.spring.core.user.User;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class ArticleCommandServiceTest {
  private ArticleRepository articleRepository;
  private ArticleCommandService articleCommandService;
  private User user;

  @BeforeEach
  public void setUp() {
    articleRepository = mock(ArticleRepository.class);
    when(articleRepository.findBySlug(anyString())).thenReturn(Optional.empty());
    articleCommandService = new ArticleCommandService(articleRepository);
    user = new User("john@jacob.com", "johnjacob", "123", "", "");
  }

  @Test
  public void should_create_article_with_plain_slug_when_free() {
    Article article =
        articleCommandService.createArticle(
            new NewArticleParam("How to train", "desc", "body", Arrays.asList("dragons")), user);

    assertEquals("how-to-train", article.getSlug());
    verify(articleRepository).save(article);
  }

  @Test
  public void should_create_article_with_suffixed_slug_when_taken() {
    Article existing = new Article("How to train", "d", "b", Arrays.asList(), user.getId());
    when(articleRepository.findBySlug(eq("how-to-train"))).thenReturn(Optional.of(existing));

    Article article =
        articleCommandService.createArticle(
            new NewArticleParam("How to train", "desc", "body", null), user);

    assertEquals("how-to-train-" + article.getId().substring(0, 8), article.getSlug());
    assertEquals(0, article.getTags().size());
    verify(articleRepository).save(article);
  }

  @Test
  public void should_keep_slug_when_update_matches_own_slug() {
    Article article = new Article("How to train", "desc", "body", Arrays.asList(), user.getId());
    Article loaded = new Article("How to train", "desc", "body", Arrays.asList(), user.getId());
    ReflectionTestUtils.setField(loaded, "id", article.getId());
    when(articleRepository.findBySlug(eq("how-to-train"))).thenReturn(Optional.of(loaded));

    articleCommandService.updateArticle(
        article, new UpdateArticleParam("How to train", "new body", ""));

    assertEquals("how-to-train", article.getSlug());
    assertEquals("new body", article.getBody());
    verify(articleRepository).save(article);
  }

  @Test
  public void should_keep_suffixed_slug_when_update_resends_same_title() {
    Article article = new Article("How to train", "desc", "body", Arrays.asList(), user.getId());
    article.ensureUniqueSlug(slug -> true);
    String suffixedSlug = article.getSlug();

    articleCommandService.updateArticle(
        article, new UpdateArticleParam("How to train", "new body", ""));

    assertEquals("how-to-train-" + article.getId().substring(0, 8), suffixedSlug);
    assertEquals(suffixedSlug, article.getSlug());
  }

  @Test
  public void should_suffix_slug_when_update_collides_with_another_article() {
    Article other = new Article("New title", "desc", "body", Arrays.asList(), user.getId());
    when(articleRepository.findBySlug(eq("new-title"))).thenReturn(Optional.of(other));
    Article article = new Article("Old title", "desc", "body", Arrays.asList(), user.getId());

    articleCommandService.updateArticle(article, new UpdateArticleParam("New title", "", ""));

    assertEquals("new-title-" + article.getId().substring(0, 8), article.getSlug());
  }

  @Test
  public void should_replace_tags_when_update_has_tag_list() {
    Article article =
        new Article("title", "desc", "body", Arrays.asList("java", "spring"), user.getId());
    UpdateArticleParam param = new UpdateArticleParam("", "", "");
    param.setTagList(Arrays.asList("go"));

    articleCommandService.updateArticle(article, param);

    assertEquals(
        Arrays.asList("go"),
        article.getTags().stream().map(Tag::getName).collect(Collectors.toList()));
  }

  @Test
  public void should_keep_tags_when_update_has_no_tag_list() {
    Article article =
        new Article("title", "desc", "body", Arrays.asList("java", "spring"), user.getId());

    articleCommandService.updateArticle(article, new UpdateArticleParam("", "", ""));

    assertEquals(
        Arrays.asList("java", "spring"),
        article.getTags().stream().map(Tag::getName).collect(Collectors.toList()));
  }

  @Test
  public void should_clear_tags_when_update_has_empty_tag_list() {
    Article article =
        new Article("title", "desc", "body", Arrays.asList("java", "spring"), user.getId());
    UpdateArticleParam param = new UpdateArticleParam("", "", "");
    param.setTagList(Arrays.asList());

    articleCommandService.updateArticle(article, param);

    assertEquals(0, article.getTags().size());
    verify(articleRepository).save(article);
  }
}
