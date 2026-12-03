package io.spring.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.url=jdbc:sqlite:build/test.db")
public class ErrorResponseTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private TestRestTemplate restTemplate;

  @Test
  public void should_return_empty_body_for_malformed_json() throws Exception {
    mockMvc
        .perform(post("/users").contentType(MediaType.APPLICATION_JSON).content("{\"user\":"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(""));
  }

  @Test
  public void should_return_error_page_json_for_unknown_url() {
    String name = "u" + UUID.randomUUID().toString().substring(0, 8);
    HttpHeaders jsonHeaders = new HttpHeaders();
    jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
    String user =
        restTemplate.postForObject(
            "/users",
            new HttpEntity<>(
                "{\"user\":{\"email\":\""
                    + name
                    + "@example.com\",\"username\":\""
                    + name
                    + "\",\"password\":\"password123\"}}",
                jsonHeaders),
            String.class);

    HttpHeaders headers = new HttpHeaders();
    headers.setAccept(List.of(MediaType.APPLICATION_JSON));
    headers.set("Authorization", "Token " + JsonPath.read(user, "$.user.token"));
    ResponseEntity<String> response =
        restTemplate.exchange(
            "/no-such-endpoint", HttpMethod.GET, new HttpEntity<>(headers), String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat((Integer) JsonPath.read(response.getBody(), "$.status")).isEqualTo(404);
    assertThat((String) JsonPath.read(response.getBody(), "$.error")).isEqualTo("Not Found");
    assertThat((String) JsonPath.read(response.getBody(), "$.path")).isEqualTo("/no-such-endpoint");
  }
}
