package io.spring.graphql;

import static java.util.Arrays.asList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.netflix.graphql.dgs.DgsQueryExecutor;
import graphql.ErrorType;
import graphql.GraphQLError;
import io.spring.application.TagsQueryService;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
public class TagDatafetcherTest {
  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @Autowired private MockMvc mvc;

  @MockBean private TagsQueryService tagsQueryService;

  @Test
  public void should_query_tags_through_graphql() {
    when(tagsQueryService.allTags()).thenReturn(asList("java", "spring"));

    List<String> tags = dgsQueryExecutor.executeAndExtractJsonPath("{ tags }", "data.tags");

    Assertions.assertEquals(asList("java", "spring"), tags);
  }

  @Test
  public void should_return_validation_error_for_unknown_field() {
    List<GraphQLError> errors = dgsQueryExecutor.execute("{ unknownField }").getErrors();

    Assertions.assertEquals(1, errors.size());
    Assertions.assertEquals(ErrorType.ValidationError, errors.get(0).getErrorType());
    Assertions.assertTrue(errors.get(0).getMessage().contains("unknownField"));
  }

  @Test
  public void should_serve_tags_over_graphql_endpoint_without_authentication() throws Exception {
    when(tagsQueryService.allTags()).thenReturn(asList("java", "spring"));

    mvc.perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\":\"{ tags }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.tags[0]").value("java"))
        .andExpect(jsonPath("$.data.tags[1]").value("spring"));
  }
}
