package io.spring.graphql;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.url=jdbc:sqlite:build/test.db")
public class GraphQLHttpAuthTest {

  private static final MediaType APPLICATION_GRAPHQL =
      MediaType.parseMediaType("application/graphql");

  @Autowired private MockMvc mockMvc;

  private String username;
  private String token;

  @BeforeEach
  public void setUp() throws Exception {
    username = "g" + UUID.randomUUID().toString().substring(0, 8);
    token = register(username);
  }

  private String register(String name) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/users")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"user\":{\"email\":\""
                            + name
                            + "@example.com\",\"username\":\""
                            + name
                            + "\",\"password\":\"password123\"}}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.user.token");
  }

  @Test
  public void should_resolve_current_user_through_json_endpoint() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .header("Authorization", "Token " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\": \"{ me { username token } }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.me.username").value(username))
        .andExpect(jsonPath("$.data.me.token").value(token));
  }

  @Test
  public void should_resolve_current_user_through_raw_graphql_endpoint() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .header("Authorization", "Token " + token)
                .contentType(APPLICATION_GRAPHQL)
                .content("{ me { username token } }"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.me.username").value(username))
        .andExpect(jsonPath("$.data.me.token").value(token));
  }

  @Test
  public void should_return_validation_errors_through_raw_graphql_endpoint() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(APPLICATION_GRAPHQL)
                .content(
                    "mutation { createUser(input: {email: \"x@example.com\", username: \""
                        + username
                        + "\", password: \"password123\"}) { ... on Error { errors { key value } } } }"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createUser.errors[0].key").value("username"))
        .andExpect(jsonPath("$.data.createUser.errors[0].value[0]").value("duplicated username"));
  }

  @Test
  public void should_require_authentication_for_schema_json() throws Exception {
    mockMvc.perform(get("/schema.json")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_serve_schema_json_with_jwt_token() throws Exception {
    mockMvc
        .perform(get("/schema.json").header("Authorization", "Token " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__schema.mutationType.name").value("Mutation"));
  }

  @Test
  public void should_return_field_error_for_duplicated_email_on_update() throws Exception {
    String other = "g" + UUID.randomUUID().toString().substring(0, 8);
    register(other);

    mockMvc
        .perform(
            post("/graphql")
                .header("Authorization", "Token " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"query\": \"mutation { updateUser(changes: {email: \\\""
                        + other
                        + "@example.com\\\"}) { user { email } } }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.errors[0].extensions.email[0]").value("email already exist"));
  }
}
