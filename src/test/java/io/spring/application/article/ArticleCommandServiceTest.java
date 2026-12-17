package io.spring.application.article;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.spring.application.ArticleQueryService;
import io.spring.application.data.ArticleData;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Covers ArticleCommandService create/update with real validation and persistence
// (application/article/ArticleCommandService.java, NewArticleParam.java, UpdateArticleParam.java,
// DuplicatedArticleValidator.java).
@SpringBootTest
public class ArticleCommandServiceTest {

  @DynamicPropertySource
  static void isolatedDatabase(DynamicPropertyRegistry registry) throws IOException {
    File db = File.createTempFile("article-command-service-test", ".db");
    db.deleteOnExit();
    registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + db.getAbsolutePath());
  }

  @Autowired private ArticleCommandService articleCommandService;
  @Autowired private ArticleRepository articleRepository;
  @Autowired private ArticleQueryService articleQueryService;
  @Autowired private UserRepository userRepository;

  private User author;
  private String suffix;

  @BeforeEach
  public void setUp() {
    suffix = UUID.randomUUID().toString().substring(0, 8);
    author = new User(suffix + "@example.com", "author-" + suffix, "pw", "", "");
    userRepository.save(author);
  }

  private NewArticleParam param(String title) {
    return new NewArticleParam(
        title, "Ever wonder how?", "You have to believe", Arrays.asList("dragons", "training"));
  }

  @Test
  public void create_persists_article_with_slug_tags_and_author() {
    String title = "How To Train Your Dragon " + suffix;

    Article created = articleCommandService.createArticle(param(title), author);

    Article stored = articleRepository.findById(created.getId()).get();
    assertEquals(Article.toSlug(title), stored.getSlug());
    assertEquals(author.getId(), stored.getUserId());
    assertEquals("Ever wonder how?", stored.getDescription());
    assertEquals("You have to believe", stored.getBody());

    ArticleData view = articleQueryService.findBySlug(stored.getSlug(), author).get();
    assertEquals(title, view.getTitle());
    assertTrue(view.getTagList().containsAll(Arrays.asList("dragons", "training")));
    assertEquals(author.getUsername(), view.getProfileData().getUsername());
    assertFalse(view.isFavorited());
    assertEquals(0, view.getFavoritesCount());
  }

  @Test
  public void create_rejects_blank_title_description_and_body() {
    NewArticleParam blank = new NewArticleParam(" ", "", null, Arrays.asList("x"));

    ConstraintViolationException ex =
        assertThrows(
            ConstraintViolationException.class,
            () -> articleCommandService.createArticle(blank, author));

    Set<String> fields =
        ex.getConstraintViolations().stream()
            .filter(v -> "can't be empty".equals(v.getMessage()))
            .map(v -> v.getPropertyPath().toString().replaceAll(".*\\.", ""))
            .collect(Collectors.toSet());
    assertEquals(Set.of("title", "description", "body"), fields);
  }

  @Test
  public void create_rejects_title_whose_slug_already_exists() {
    String title = "Unique Title " + suffix;
    articleCommandService.createArticle(param(title), author);

    ConstraintViolationException ex =
        assertThrows(
            ConstraintViolationException.class,
            () -> articleCommandService.createArticle(param(title.toUpperCase()), author));

    assertTrue(
        ex.getConstraintViolations().stream()
            .anyMatch(
                v ->
                    v.getPropertyPath().toString().endsWith(".title")
                        && "article name exists".equals(v.getMessage())));
  }

  @Test
  public void update_with_only_body_keeps_title_and_slug() {
    Article created = articleCommandService.createArticle(param("Body Only " + suffix), author);
    String slug = created.getSlug();

    articleCommandService.updateArticle(created, new UpdateArticleParam("", "new body", ""));

    Article stored = articleRepository.findBySlug(slug).get();
    assertEquals("Body Only " + suffix, stored.getTitle());
    assertEquals("new body", stored.getBody());
    assertEquals("Ever wonder how?", stored.getDescription());
  }

  @Test
  public void update_title_moves_article_to_new_slug() {
    Article created = articleCommandService.createArticle(param("Old Name " + suffix), author);
    String oldSlug = created.getSlug();

    Article updated =
        articleCommandService.updateArticle(
            created, new UpdateArticleParam("New Name " + suffix, "", "new description"));

    assertEquals(Article.toSlug("New Name " + suffix), updated.getSlug());
    assertFalse(articleRepository.findBySlug(oldSlug).isPresent());
    Article stored = articleRepository.findBySlug(updated.getSlug()).get();
    assertEquals(created.getId(), stored.getId());
    assertEquals("New Name " + suffix, stored.getTitle());
    assertEquals("new description", stored.getDescription());
    assertEquals("You have to believe", stored.getBody());
  }

  @Test
  public void update_with_default_param_changes_nothing() {
    Article created = articleCommandService.createArticle(param("Unchanged " + suffix), author);

    articleCommandService.updateArticle(created, new UpdateArticleParam());

    Article stored = articleRepository.findById(created.getId()).get();
    assertEquals("Unchanged " + suffix, stored.getTitle());
    assertEquals(created.getSlug(), stored.getSlug());
    assertEquals("Ever wonder how?", stored.getDescription());
    assertEquals("You have to believe", stored.getBody());
  }
}
