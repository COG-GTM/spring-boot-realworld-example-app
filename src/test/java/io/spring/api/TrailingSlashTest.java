package io.spring.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
public class TrailingSlashTest {

  @Autowired private MockMvc mockMvc;

  @Test
  public void should_match_articles_with_trailing_slash() throws Exception {
    mockMvc
        .perform(get("/articles/"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.articles").isArray());
  }

  @Test
  public void should_still_require_auth_for_user_with_trailing_slash() throws Exception {
    mockMvc.perform(get("/user/")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_require_auth_for_feed_with_trailing_slash() throws Exception {
    mockMvc.perform(get("/articles/feed/")).andExpect(status().isUnauthorized());
  }
}
