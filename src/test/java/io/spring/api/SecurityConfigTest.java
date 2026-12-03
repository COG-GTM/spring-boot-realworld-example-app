package io.spring.api;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.url=jdbc:sqlite:build/test.db")
public class SecurityConfigTest {

  @Autowired private MockMvc mockMvc;

  @Test
  public void should_allow_cors_preflight_without_token() throws Exception {
    mockMvc
        .perform(
            options("/user")
                .header(HttpHeaders.ORIGIN, "http://example.com")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
        .andExpect(
            header()
                .string(
                    HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                    allOf(containsString("Authorization"), containsString("Content-Type"))));
  }

  @Test
  public void should_permit_plain_options_request_without_token() throws Exception {
    mockMvc.perform(options("/user")).andExpect(status().isOk());
  }

  @Test
  public void should_require_auth_for_unknown_url_without_token() throws Exception {
    mockMvc.perform(get("/no-such-endpoint")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_require_auth_for_creating_article_without_token() throws Exception {
    mockMvc
        .perform(post("/articles").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  public void should_permit_graphiql_sub_paths_without_token() throws Exception {
    mockMvc.perform(get("/graphiql/index.html")).andExpect(status().isNotFound());
  }

  @Test
  public void should_return_empty_body_for_unsupported_media_type() throws Exception {
    mockMvc
        .perform(post("/users").contentType(MediaType.TEXT_PLAIN).content("hello"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(content().string(""));
  }

  @Test
  @WithMockUser
  public void should_return_empty_body_for_unsupported_method() throws Exception {
    mockMvc
        .perform(delete("/tags"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(content().string(""));
  }
}
