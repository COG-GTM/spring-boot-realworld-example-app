package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
public class GraphQLHttpConfigTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private ObjectMapper objectMapper;

  @Test
  public void should_keep_unwrap_root_value_enabled_for_rest_api() {
    assertTrue(objectMapper.isEnabled(DeserializationFeature.UNWRAP_ROOT_VALUE));
  }

  @Test
  public void should_accept_mutation_with_variables_and_return_validation_errors()
      throws Exception {
    String body =
        "{\"query\": \"mutation($input: CreateUserInput) { createUser(input: $input) {"
            + " __typename ... on Error { message } } }\","
            + " \"variables\": {\"input\": {\"email\": \"not-an-email\","
            + " \"username\": \"\", \"password\": \"\"}}}";

    mockMvc
        .perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createUser.__typename").value("Error"))
        .andExpect(jsonPath("$.data.createUser.message").value("BAD_REQUEST"));
  }

  @Test
  public void should_return_unauthenticated_error_for_bad_login() throws Exception {
    String body =
        "{\"query\": \"mutation { login(email: \\\"nobody@example.com\\\","
            + " password: \\\"wrong\\\") { user { email } } }\"}";

    mockMvc
        .perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors[0].message").value("invalid email or password"))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.errors[0].path[0]").value("login"));
  }
}
