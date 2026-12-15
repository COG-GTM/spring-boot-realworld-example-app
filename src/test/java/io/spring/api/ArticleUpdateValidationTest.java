package io.spring.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.spring.application.article.ArticleCommandService;
import io.spring.application.article.UpdateArticleCommand;
import io.spring.application.article.UpdateArticleParam;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=1")
@AutoConfigureMockMvc
class ArticleUpdateValidationTest {
  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private UserRepository userRepository;
  @Autowired private JwtService jwtService;
  @Autowired private ArticleRepository articleRepository;
  @Autowired private ArticleCommandService articleCommandService;

  private Article targetArticle;
  private Article otherArticle;
  private String authorization;

  @BeforeEach
  void setUp() {
    String id = UUID.randomUUID().toString();
    User author = new User(id + "@example.com", id, "", "", "");
    userRepository.save(author);
    authorization = "Token " + jwtService.toToken(author);
    targetArticle = new Article("Target " + id, "Description", "Body", List.of(), author.getId());
    otherArticle = new Article("Other " + id, "Description", "Body", List.of(), author.getId());
    articleRepository.save(targetArticle);
    articleRepository.save(otherArticle);
  }

  @Test
  void restRejectsDuplicateTitle() throws Exception {
    updateRest(Map.of("title", otherArticle.getTitle()))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().json("{\"errors\":{\"title\":[\"article name exists\"]}}", true));
  }

  @Test
  void restAcceptsOwnTitle() throws Exception {
    updateRest(Map.of("title", targetArticle.getTitle()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.article.slug").value(targetArticle.getSlug()));
  }

  @Test
  void restAcceptsUnusedTitleAndReturnsNewSlug() throws Exception {
    String uniqueSuffix = UUID.randomUUID().toString();
    String newTitle = "New title " + uniqueSuffix;
    updateRest(Map.of("title", newTitle))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.article.title").value(newTitle))
        .andExpect(jsonPath("$.article.slug").value("new-title-" + uniqueSuffix));
  }

  @Test
  void restAcceptsUpdateWithoutTitle() throws Exception {
    updateRest(Map.of("body", "Edited body"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.article.slug").value(targetArticle.getSlug()))
        .andExpect(jsonPath("$.article.body").value("Edited body"));
  }

  @Test
  void graphqlRejectsDuplicateTitleAsValidationError() throws Exception {
    updateGraphql(Map.of("title", otherArticle.getTitle()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors.length()").value(1))
        .andExpect(jsonPath("$.errors[0].path[0]").value("updateArticle"))
        .andExpect(
            jsonPath("$.errors[0].message")
                .value("updateArticle.command.title: article name exists"))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.errors[0].extensions.title[0]").value("article name exists"))
        .andExpect(jsonPath("$.data.updateArticle").doesNotExist());
  }

  @Test
  void graphqlAcceptsOwnTitle() throws Exception {
    updateGraphql(Map.of("title", targetArticle.getTitle()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.updateArticle.article.slug").value(targetArticle.getSlug()));
  }

  @Test
  void graphqlAcceptsUpdateWithoutTitle() throws Exception {
    updateGraphql(Map.of("body", "Edited body"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.updateArticle.article.slug").value(targetArticle.getSlug()))
        .andExpect(jsonPath("$.data.updateArticle.article.body").value("Edited body"));
  }

  @Test
  void commandServiceRejectsDifferentTitleWithSameSlugBeforeChangingArticle() {
    String collidingTitle = otherArticle.getTitle().toUpperCase(Locale.ROOT);
    String originalTitle = targetArticle.getTitle();

    assertThatThrownBy(
            () ->
                articleCommandService.updateArticle(
                    new UpdateArticleCommand(
                        targetArticle, new UpdateArticleParam(collidingTitle, null, null))))
        .isInstanceOf(ConstraintViolationException.class)
        .hasMessageEndingWith(".title: article name exists");
    assertThat(targetArticle.getTitle()).isEqualTo(originalTitle);
  }

  @Test
  void restAcceptsUnusedTitleAndRegeneratesSlug() throws Exception {
    String newTitle = "Renamed " + UUID.randomUUID();
    updateRest(Map.of("title", newTitle))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.article.title").value(newTitle))
        .andExpect(jsonPath("$.article.slug").value(Article.toSlug(newTitle)));
    assertThat(articleRepository.findBySlug(targetArticle.getSlug())).isEmpty();
  }

  @Test
  void restAcceptsEmptyTitleWithoutChangingIt() throws Exception {
    updateRest(Map.of("title", "", "body", "Edited body"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.article.title").value(targetArticle.getTitle()))
        .andExpect(jsonPath("$.article.slug").value(targetArticle.getSlug()))
        .andExpect(jsonPath("$.article.body").value("Edited body"));
  }

  @Test
  void graphqlAcceptsUnusedTitleAndRegeneratesSlug() throws Exception {
    String newTitle = "Renamed " + UUID.randomUUID();
    updateGraphql(Map.of("title", newTitle))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.updateArticle.article.title").value(newTitle))
        .andExpect(jsonPath("$.data.updateArticle.article.slug").value(Article.toSlug(newTitle)));
  }

  @Test
  void restDuplicateTitleLeavesStoredArticleUnchanged() throws Exception {
    updateRest(Map.of("title", otherArticle.getTitle(), "body", "Edited body"))
        .andExpect(status().isUnprocessableEntity());
    Article stored = articleRepository.findById(targetArticle.getId()).get();
    assertThat(stored.getTitle()).isEqualTo(targetArticle.getTitle());
    assertThat(stored.getBody()).isEqualTo("Body");
  }

  private ResultActions updateRest(Map<String, String> changes) throws Exception {
    return mvc.perform(
        put("/articles/{slug}", targetArticle.getSlug())
            .header("Authorization", authorization)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsBytes(Map.of("article", changes))));
  }

  private ResultActions updateGraphql(Map<String, String> changes) throws Exception {
    String query =
        "mutation Update($slug: String!, $changes: UpdateArticleInput!) { "
            + "updateArticle(slug: $slug, changes: $changes) { article { slug title body } } }";
    return mvc.perform(
        post("/graphql")
            .header("Authorization", authorization)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                objectMapper.writeValueAsBytes(
                    Map.of(
                        "query",
                        query,
                        "variables",
                        Map.of("slug", targetArticle.getSlug(), "changes", changes)))));
  }
}
