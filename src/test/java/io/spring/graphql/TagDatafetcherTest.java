package io.spring.graphql;

import static java.util.Arrays.asList;
import static org.mockito.Mockito.when;

import com.netflix.graphql.dgs.DgsQueryExecutor;
import io.spring.application.TagsQueryService;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
public class TagDatafetcherTest {
  @Autowired private DgsQueryExecutor dgsQueryExecutor;

  @MockBean private TagsQueryService tagsQueryService;

  @Test
  public void should_query_tags_through_graphql() {
    when(tagsQueryService.allTags()).thenReturn(asList("java", "spring"));

    List<String> tags = dgsQueryExecutor.executeAndExtractJsonPath("{ tags }", "data.tags");

    Assertions.assertEquals(asList("java", "spring"), tags);
  }

  @Test
  public void should_return_validation_error_for_unknown_field() {
    Assertions.assertFalse(dgsQueryExecutor.execute("{ unknownField }").getErrors().isEmpty());
  }
}
