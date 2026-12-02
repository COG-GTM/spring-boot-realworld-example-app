package io.spring;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
public class RealworldApplicationTests {

  @Autowired private MockMvc mvc;

  @Test
  public void contextLoads() {}

  @Test
  public void should_execute_graphql_query() throws Exception {
    mvc.perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\":\"{ tags }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.tags").isArray());
  }

  @Test
  public void should_serve_graphql_schema_json() throws Exception {
    mvc.perform(get("/schema.json").with(user("tester")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.__schema.queryType.name").value("Query"));
  }
}
