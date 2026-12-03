package io.spring.graphql;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
public class GraphQLRequestHandlingTest {

  private static final String CREATE_USER =
      "mutation CreateUser($input: CreateUserInput) { createUser(input: $input) {"
          + " __typename ... on UserPayload { user { email username token } }"
          + " ... on Error { message errors { key value } } } }";

  @Autowired private MockMvc mockMvc;

  @Autowired private ObjectMapper objectMapper;

  private String email;
  private String username;

  @BeforeEach
  public void setUp() {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    email = "gql-" + suffix + "@example.com";
    username = "gql-" + suffix;
  }

  private String jsonBody(String query, Map<String, Object> variables) throws Exception {
    return objectMapper.writeValueAsString(Map.of("query", query, "variables", variables));
  }

  private String createUserAndGetToken() throws Exception {
    String response =
        mockMvc
            .perform(
                post("/graphql")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        jsonBody(
                            CREATE_USER,
                            Map.of(
                                "input",
                                Map.of(
                                    "email", email, "username", username, "password", "secret")))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(response, "$.data.createUser.user.token");
  }

  @Test
  public void should_resolve_variables_in_json_request() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonBody(
                        CREATE_USER,
                        Map.of(
                            "input",
                            Map.of("email", email, "username", username, "password", "secret")))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.createUser.__typename").value("UserPayload"))
        .andExpect(jsonPath("$.data.createUser.user.email").value(email))
        .andExpect(jsonPath("$.data.createUser.user.username").value(username))
        .andExpect(jsonPath("$.data.createUser.user.token", not(emptyOrNullString())));
  }

  @Test
  public void should_return_error_payload_for_invalid_create_user_input() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonBody(
                        CREATE_USER,
                        Map.of(
                            "input",
                            Map.of(
                                "email", "not-an-email", "username", username, "password", "x")))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createUser.__typename").value("Error"))
        .andExpect(jsonPath("$.data.createUser.message").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.data.createUser.errors[0].key").value("email"))
        .andExpect(jsonPath("$.data.createUser.errors[0].value[0]").value("should be an email"));
  }

  @Test
  public void should_forward_authorization_header_for_raw_graphql_request() throws Exception {
    String token = createUserAndGetToken();

    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.parseMediaType("application/graphql"))
                .header("Authorization", "Token " + token)
                .content("{ me { email username token } }"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.me.email").value(email))
        .andExpect(jsonPath("$.data.me.username").value(username))
        .andExpect(jsonPath("$.data.me.token").value(token));
  }

  @Test
  public void should_map_constraint_violation_to_bad_request_error() throws Exception {
    String token = createUserAndGetToken();

    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Token " + token)
                .content(
                    jsonBody(
                        "mutation CreateArticle($input: CreateArticleInput!) {"
                            + " createArticle(input: $input) { article { slug } } }",
                        Map.of(
                            "input", Map.of("title", "", "description", "desc", "body", "body")))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createArticle").doesNotExist())
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.errors[0].extensions.title[0]").value("can't be empty"))
        .andExpect(jsonPath("$.errors[0].path[0]").value("createArticle"));
  }

  @Test
  public void should_delegate_other_exceptions_to_default_handler() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonBody(
                        "mutation { createArticle(input: {title: \"t\", description: \"d\","
                            + " body: \"b\"}) { article { slug } } }",
                        Map.of())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createArticle").doesNotExist())
        .andExpect(jsonPath("$.errors[0].path[0]").value("createArticle"))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("INTERNAL"))
        .andExpect(jsonPath("$.errors[0].message", containsString("AuthenticationException")));
  }

  @Test
  public void should_require_authentication_for_schema_json() throws Exception {
    mockMvc.perform(get("/schema.json")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_keep_root_value_unwrapping_for_rest_object_mapper() {
    assertTrue(objectMapper.isEnabled(DeserializationFeature.UNWRAP_ROOT_VALUE));
  }
}
