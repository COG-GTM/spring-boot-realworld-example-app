package io.spring.graphql;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.netflix.graphql.dgs.DgsQueryExecutor;
import graphql.introspection.IntrospectionQuery;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.graphql.server.WebGraphQlRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
public class GraphQLHttpConfig {

  private static final TypeReference<Map<String, Object>> REQUEST_BODY_TYPE =
      new TypeReference<>() {};

  private static final MediaType APPLICATION_GRAPHQL =
      MediaType.parseMediaType("application/graphql");

  // Serves /graphql the way the DGS 4.x controller did: JSON bodies under any content type
  // (without the global UNWRAP_ROOT_VALUE setting), raw application/graphql bodies, multipart
  // "operations", an "Invalid query" 400 for unparsable JSON, and /schema.json introspection.
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public RouterFunction<ServerResponse> legacyDgsRouterFunction(
      WebGraphQlHandler webGraphQlHandler,
      DgsQueryExecutor dgsQueryExecutor,
      ObjectMapper objectMapper) {
    ObjectMapper graphQlObjectMapper =
        objectMapper.copy().disable(DeserializationFeature.UNWRAP_ROOT_VALUE);
    return RouterFunctions.route()
        .POST(
            "/graphql",
            request -> {
              MediaType contentType = request.headers().contentType().orElse(null);
              Map<String, Object> body;
              try {
                if (contentType != null && APPLICATION_GRAPHQL.includes(contentType)) {
                  body = Map.of("query", request.body(String.class));
                } else if (contentType != null
                    && MediaType.MULTIPART_FORM_DATA.includes(contentType)) {
                  body =
                      graphQlObjectMapper.readValue(
                          request.param("operations").orElse("null"), REQUEST_BODY_TYPE);
                } else {
                  body =
                      graphQlObjectMapper.readValue(request.body(String.class), REQUEST_BODY_TYPE);
                }
              } catch (JsonProcessingException e) {
                return ServerResponse.badRequest().body("Invalid query - " + e.getMessage() + ".");
              }
              WebGraphQlRequest graphQlRequest =
                  new WebGraphQlRequest(
                      request.uri(),
                      request.headers().asHttpHeaders(),
                      new LinkedMultiValueMap<>(),
                      request.remoteAddress().orElse(null),
                      request.attributes(),
                      body,
                      UUID.randomUUID().toString(),
                      LocaleContextHolder.getLocale());
              return ServerResponse.async(
                  webGraphQlHandler
                      .handleRequest(graphQlRequest)
                      .map(
                          response ->
                              ServerResponse.ok()
                                  .contentType(MediaType.APPLICATION_JSON)
                                  .body(response.toMap()))
                      .toFuture());
            })
        .route(
            RequestPredicates.path("/schema.json")
                .and(RequestPredicates.methods(HttpMethod.GET, HttpMethod.HEAD)),
            request ->
                ServerResponse.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(
                        dgsQueryExecutor
                            .execute(IntrospectionQuery.INTROSPECTION_QUERY)
                            .toSpecification()))
        .build();
  }
}
