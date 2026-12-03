package io.spring.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class WebSecurityConfigTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private TestRestTemplate restTemplate;

  @Test
  public void should_return_404_not_401_for_missing_public_resource() {
    ResponseEntity<String> response =
        restTemplate.getForEntity("/articles/no-such-article-slug", String.class);
    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
  }

  @Test
  public void should_allow_anonymous_access_to_graphiql() {
    ResponseEntity<String> response = restTemplate.getForEntity("/graphiql", String.class);
    assertNotEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    assertNotEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
  }

  @Test
  public void should_allow_anonymous_access_to_public_get_endpoints() throws Exception {
    mockMvc.perform(get("/tags")).andExpect(status().isOk());
    mockMvc.perform(get("/articles")).andExpect(status().isOk());
  }

  @Test
  public void should_require_authentication_for_feed() throws Exception {
    mockMvc.perform(get("/articles/feed")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_require_authentication_for_writes() throws Exception {
    mockMvc
        .perform(
            post("/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"article\": {\"title\": \"t\", \"description\": \"d\", \"body\": \"b\"}}"))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get("/user")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_reject_invalid_token() throws Exception {
    mockMvc
        .perform(get("/user").header(HttpHeaders.AUTHORIZATION, "Token not-a-real-jwt"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  public void should_permit_cors_preflight_without_authentication() throws Exception {
    mockMvc
        .perform(
            options("/articles/feed")
                .header(HttpHeaders.ORIGIN, "http://example.com")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"));
  }
}
