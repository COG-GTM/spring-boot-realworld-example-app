package io.spring.api.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.spring.JacksonCustomizations;
import io.spring.api.ArticlesApi;
import io.spring.application.ArticleQueryService;
import io.spring.application.article.ArticleCommandService;
import io.spring.core.service.JwtService;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.mybatis.readservice.UserReadService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ArticlesApi.class)
@Import({WebSecurityConfig.class, JacksonCustomizations.class})
public class WebSecurityConfigTest {
  @Autowired private MockMvc mvc;

  @MockBean private ArticleQueryService articleQueryService;
  @MockBean private ArticleCommandService articleCommandService;
  @MockBean private UserRepository userRepository;
  @MockBean private UserReadService userReadService;
  @MockBean private JwtService jwtService;

  @Test
  public void should_allow_cors_preflight_without_token() throws Exception {
    mvc.perform(
            options("/articles/feed")
                .header("Origin", "http://localhost:4100")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "Authorization"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "*"));
  }

  @Test
  public void should_reject_cors_preflight_for_disallowed_header() throws Exception {
    mvc.perform(
            options("/articles")
                .header("Origin", "http://localhost:4100")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-Not-Allowed"))
        .andExpect(status().isForbidden());
  }

  @Test
  public void should_return_401_for_protected_post_without_token() throws Exception {
    mvc.perform(post("/articles").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  public void should_return_401_for_feed_with_invalid_token() throws Exception {
    mvc.perform(get("/articles/feed").header("Authorization", "Token not-a-valid-token"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  public void should_permit_graphql_endpoint_without_token() throws Exception {
    int status =
        mvc.perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andReturn()
            .getResponse()
            .getStatus();
    org.junit.jupiter.api.Assertions.assertNotEquals(401, status);
    org.junit.jupiter.api.Assertions.assertNotEquals(403, status);
  }
}
