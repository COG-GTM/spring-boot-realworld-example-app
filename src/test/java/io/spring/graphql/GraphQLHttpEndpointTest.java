package io.spring.graphql;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.url=jdbc:sqlite:build/test.db")
public class GraphQLHttpEndpointTest {

  @Autowired private MockMvc mockMvc;

  @Test
  public void should_accept_graphql_request_body() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  public void should_return_unauthenticated_error_for_invalid_login() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"query\": \"mutation { login(email: \\\"nobody@example.com\\\", password:"
                        + " \\\"wrong\\\") { user { email } } }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("UNAUTHENTICATED"));
  }

  @Test
  public void should_return_error_for_password_over_72_bytes() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"query\": \"mutation { createUser(input: {email: \\\"long@example.com\\\","
                        + " username: \\\"longpassword\\\", password: \\\""
                        + "\u00e9".repeat(37)
                        + "\\\"}) { ... on Error { errors { key value } } } }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.createUser.errors[0].key").value("password"))
        .andExpect(
            jsonPath("$.data.createUser.errors[0].value[0]")
                .value("is too long (maximum is 72 bytes)"));
  }

  @Test
  public void should_not_serve_graphiql_outside_dev_profile() throws Exception {
    mockMvc.perform(get("/graphiql")).andExpect(status().isNotFound());
  }

  @Test
  public void should_accept_raw_graphql_query() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.parseMediaType("application/graphql"))
                .content("{ __typename }"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  @WithMockUser
  public void should_serve_schema_json_introspection() throws Exception {
    mockMvc
        .perform(get("/schema.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__schema.queryType.name").value("Query"));
  }

  @Test
  @WithMockUser
  public void should_answer_head_schema_json() throws Exception {
    mockMvc.perform(head("/schema.json")).andExpect(status().isOk());
  }

  @Test
  public void should_accept_json_body_sent_as_text_plain() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.TEXT_PLAIN)
                .content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  public void should_accept_json_body_without_content_type() throws Exception {
    mockMvc
        .perform(post("/graphql").content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  public void should_accept_multipart_operations() throws Exception {
    mockMvc
        .perform(
            multipart("/graphql")
                .param("operations", "{\"query\": \"{ __typename }\"}")
                .param("map", "{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  public void should_explain_malformed_json_body() throws Exception {
    mockMvc
        .perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content("{bad"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(org.hamcrest.Matchers.startsWith("Invalid query - ")));
  }

  @Test
  public void should_return_graphql_error_for_empty_query() throws Exception {
    mockMvc
        .perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors[0].message").value("The query is null or empty."));
  }

  @Test
  public void should_reject_non_object_json_without_echoing_it() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("\"{\\\"query\\\": \\\"secret\\\"}\""))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid query - No content to map to input."));
  }

  @Test
  public void should_reject_multipart_without_operations() throws Exception {
    mockMvc
        .perform(multipart("/graphql").param("map", "{}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid GraphQL request - no request body was provided"));
  }

  @Test
  public void should_accept_get_with_json_body() throws Exception {
    mockMvc
        .perform(
            get("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__typename").value("Query"));
  }

  @Test
  @WithMockUser
  public void should_serve_schema_json_on_post() throws Exception {
    mockMvc
        .perform(post("/schema.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__schema.queryType.name").value("Query"));
  }

  @Test
  public void should_reject_empty_body() throws Exception {
    mockMvc
        .perform(post("/graphql").contentType("application/graphql"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid GraphQL request - no request body was provided"));
    mockMvc
        .perform(get("/graphql"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid GraphQL request - no request body was provided"));
  }

  @Test
  public void should_reject_non_string_operation_name() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\": \"{ __typename }\", \"operationName\": 5}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid GraphQL request - operationName must be a String"));
  }

  @Test
  public void should_reject_multipart_without_map() throws Exception {
    mockMvc
        .perform(multipart("/graphql").param("operations", "{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string("Invalid GraphQL request - no request body was provided"));
  }

  @Test
  public void should_return_406_for_non_json_accept() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_XML)
                .content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isNotAcceptable());
  }

  @Test
  public void should_return_406_for_malformed_accept() throws Exception {
    mockMvc
        .perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Accept", "foo")
                .content("{\"query\": \"{ __typename }\"}"))
        .andExpect(status().isNotAcceptable());
  }

  @Test
  public void should_label_request_errors_as_json() throws Exception {
    mockMvc
        .perform(post("/graphql").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
  }
}
