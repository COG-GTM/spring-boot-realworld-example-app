package io.spring.graphql;

import com.netflix.graphql.dgs.DgsQueryExecutor;
import graphql.introspection.IntrospectionQuery;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Restores the /schema.json introspection endpoint the legacy DGS starter provided.
@RestController
@ConditionalOnProperty(
    name = "dgs.graphql.schema-json.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class SchemaJsonController {
  private final DgsQueryExecutor queryExecutor;

  public SchemaJsonController(DgsQueryExecutor queryExecutor) {
    this.queryExecutor = queryExecutor;
  }

  @GetMapping(
      value = "${dgs.graphql.schema-json.path:/schema.json}",
      produces = MediaType.APPLICATION_JSON_VALUE)
  public Map<String, Object> schema() {
    return queryExecutor.execute(IntrospectionQuery.INTROSPECTION_QUERY).toSpecification();
  }
}
