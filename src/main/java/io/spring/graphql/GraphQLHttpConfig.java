package io.spring.graphql;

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
import org.springframework.graphql.server.webmvc.GraphQlHttpHandler;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
public class GraphQLHttpConfig {

  @Bean
  public GraphQlHttpHandler graphQlHttpHandler(
      WebGraphQlHandler webGraphQlHandler, ObjectMapper objectMapper) {
    ObjectMapper graphQlObjectMapper =
        objectMapper.copy().disable(DeserializationFeature.UNWRAP_ROOT_VALUE);
    return new GraphQlHttpHandler(
        webGraphQlHandler, new MappingJackson2HttpMessageConverter(graphQlObjectMapper));
  }

  // Keeps the endpoints the DGS 4.x starter served: raw application/graphql bodies and
  // /schema.json introspection.
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public RouterFunction<ServerResponse> legacyDgsRouterFunction(
      WebGraphQlHandler webGraphQlHandler, DgsQueryExecutor dgsQueryExecutor) {
    return RouterFunctions.route()
        .POST(
            "/graphql",
            RequestPredicates.contentType(MediaType.parseMediaType("application/graphql")),
            request -> {
              WebGraphQlRequest graphQlRequest =
                  new WebGraphQlRequest(
                      request.uri(),
                      request.headers().asHttpHeaders(),
                      new LinkedMultiValueMap<>(),
                      request.remoteAddress().orElse(null),
                      request.attributes(),
                      Map.<String, Object>of("query", request.body(String.class)),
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
