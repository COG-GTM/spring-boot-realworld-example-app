package io.spring.graphql;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
public class GraphiQLDevProfileTest {

  @Autowired private MockMvc mockMvc;

  @Test
  public void should_serve_graphiql_with_dev_profile() throws Exception {
    mockMvc.perform(get("/graphiql").param("path", "/graphql")).andExpect(status().isOk());
  }

  @Test
  public void should_redirect_graphiql_to_graphql_path() throws Exception {
    mockMvc
        .perform(get("/graphiql"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("http://localhost/graphiql?path=/graphql"));
  }
}
