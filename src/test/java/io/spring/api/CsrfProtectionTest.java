package io.spring.api;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.spring.JacksonCustomizations;
import io.spring.api.security.WebSecurityConfig;
import io.spring.application.CommentQueryService;
import io.spring.application.data.CommentData;
import io.spring.application.data.ProfileData;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.comment.Comment;
import io.spring.core.comment.CommentRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import javax.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CommentsApi.class)
@Import({WebSecurityConfig.class, JacksonCustomizations.class})
@DirtiesContext
public class CsrfProtectionTest extends TestWithCurrentUser {

  private static final String COMMENT_JSON = "{\"comment\":{\"body\":\"comment content\"}}";

  @MockBean private ArticleRepository articleRepository;
  @MockBean private CommentRepository commentRepository;
  @MockBean private CommentQueryService commentQueryService;

  @Autowired private MockMvc mvc;

  private Article article;

  @BeforeEach
  public void setUp() throws Exception {
    super.setUp();
    article = new Article("title", "desc", "body", Arrays.asList("test", "java"), user.getId());
    when(articleRepository.findBySlug(eq(article.getSlug()))).thenReturn(Optional.of(article));
    Comment comment = new Comment("comment content", user.getId(), article.getId());
    CommentData commentData =
        new CommentData(
            comment.getId(),
            comment.getBody(),
            comment.getArticleId(),
            comment.getCreatedAt(),
            comment.getCreatedAt(),
            new ProfileData(
                user.getId(), user.getUsername(), user.getBio(), user.getImage(), false));
    when(commentQueryService.findById(anyString(), eq(user))).thenReturn(Optional.of(commentData));
    when(commentQueryService.findByArticleId(eq(article.getId()), eq(user)))
        .thenReturn(Collections.singletonList(commentData));
  }

  @Test
  public void should_allow_token_authenticated_post_without_cookies_and_csrf_token()
      throws Exception {
    mvc.perform(
            post("/articles/{slug}/comments", article.getSlug())
                .header("Authorization", "Token " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(COMMENT_JSON))
        .andExpect(status().isCreated());
  }

  @Test
  public void should_reject_post_with_cookie_and_without_csrf_token() throws Exception {
    mvc.perform(
            post("/articles/{slug}/comments", article.getSlug())
                .header("Authorization", "Token " + token)
                .cookie(new Cookie("session", "abc"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(COMMENT_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  public void should_allow_post_with_cookie_and_valid_csrf_token() throws Exception {
    mvc.perform(
            post("/articles/{slug}/comments", article.getSlug())
                .header("Authorization", "Token " + token)
                .cookie(new Cookie("session", "abc"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(COMMENT_JSON))
        .andExpect(status().isCreated());
  }

  @Test
  public void should_reject_post_with_cookie_and_invalid_csrf_token() throws Exception {
    mvc.perform(
            post("/articles/{slug}/comments", article.getSlug())
                .header("Authorization", "Token " + token)
                .cookie(new Cookie("session", "abc"))
                .with(csrf().useInvalidToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(COMMENT_JSON))
        .andExpect(status().isForbidden());
  }

  @Test
  public void should_not_require_csrf_token_for_safe_methods_with_cookie() throws Exception {
    mvc.perform(
            get("/articles/{slug}/comments", article.getSlug())
                .header("Authorization", "Token " + token)
                .cookie(new Cookie("session", "abc")))
        .andExpect(status().isOk());
  }
}
