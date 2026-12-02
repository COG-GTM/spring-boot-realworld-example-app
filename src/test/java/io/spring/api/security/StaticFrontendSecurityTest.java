package io.spring.api.security;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@AutoConfigureMockMvc
public class StaticFrontendSecurityTest {
  @Autowired private MockMvc mvc;

  private static ResultMatcher servedOrNotFound() {
    return result -> assertThat(result.getResponse().getStatus(), anyOf(is(200), is(404)));
  }

  @Test
  public void should_forward_root_to_index_without_auth() throws Exception {
    mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
  }

  @Test
  public void should_serve_index_html_without_auth() throws Exception {
    mvc.perform(get("/index.html"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
        .andExpect(content().string(containsString("<title>Conduit</title>")));
  }

  @Test
  public void should_serve_style_css_without_auth() throws Exception {
    mvc.perform(get("/style.css"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/css"));
  }

  @Test
  public void should_not_require_auth_for_favicon() throws Exception {
    mvc.perform(get("/favicon.ico")).andExpect(servedOrNotFound());
  }

  @Test
  public void should_allow_head_on_static_files_without_auth() throws Exception {
    mvc.perform(head("/index.html")).andExpect(status().isOk());
    mvc.perform(head("/style.css")).andExpect(status().isOk());
    mvc.perform(head("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
    mvc.perform(head("/favicon.ico")).andExpect(servedOrNotFound());
  }

  @Test
  public void should_still_require_auth_for_head_on_protected_api() throws Exception {
    mvc.perform(head("/user")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_still_require_auth_for_post_to_static_paths() throws Exception {
    mvc.perform(post("/index.html")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_still_require_auth_for_other_static_files() throws Exception {
    mvc.perform(get("/other.html")).andExpect(status().isUnauthorized());
    mvc.perform(head("/other.html")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_still_require_auth_for_protected_api() throws Exception {
    mvc.perform(get("/user")).andExpect(status().isUnauthorized());
    mvc.perform(get("/articles/feed")).andExpect(status().isUnauthorized());
  }
}
