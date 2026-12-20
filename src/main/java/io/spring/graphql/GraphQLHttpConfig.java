package io.spring.graphql;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.netflix.graphql.dgs.DgsQueryExecutor;
import graphql.introspection.IntrospectionQuery;
import java.util.List;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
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

  private static final Map<String, Object> EMPTY_QUERY_RESPONSE =
      Map.of(
          "errors",
          List.of(
              Map.of(
                  "message",
                  "The query is null or empty.",
                  "locations",
                  List.of(),
                  "extensions",
                  Map.of("errorType", "BAD_REQUEST"))));

  // Serves /graphql the way the DGS 4.x controller did: GET or POST, JSON bodies under any
  // content type (without the global UNWRAP_ROOT_VALUE setting), raw application/graphql bodies,
  // multipart "operations", its 400 texts for unparsable requests and its GraphQL error for an
  // empty query, plus /schema.json introspection.
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public RouterFunction<ServerResponse> legacyDgsRouterFunction(
      WebGraphQlHandler webGraphQlHandler,
      DgsQueryExecutor dgsQueryExecutor,
      ObjectMapper objectMapper) {
    ObjectMapper graphQlObjectMapper =
        objectMapper.copy().disable(DeserializationFeature.UNWRAP_ROOT_VALUE);
    return RouterFunctions.route()
        .route(
            RequestPredicates.path("/graphql")
                .and(RequestPredicates.methods(HttpMethod.GET, HttpMethod.POST)),
            request -> {
              MediaType contentType = request.headers().contentType().orElse(null);
              Map<String, Object> body;
              String raw =
                  contentType != null && MediaType.MULTIPART_FORM_DATA.includes(contentType)
                      ? request
                          .param("operations")
                          .filter(operations -> request.param("map").isPresent())
                          .orElse(null)
                      : request.body(String.class);
              if (raw == null || raw.isEmpty()) {
                return ServerResponse.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("Invalid GraphQL request - no request body was provided");
              }
              if (contentType != null && APPLICATION_GRAPHQL.includes(contentType)) {
                body = Map.of("query", raw);
              } else {
                JsonNode node;
                try {
                  node = graphQlObjectMapper.readTree(raw);
                } catch (JsonProcessingException e) {
                  return ServerResponse.badRequest()
                      .contentType(MediaType.APPLICATION_JSON)
                      .body("Invalid query - " + e.getMessage() + ".");
                }
                if (!node.isObject()) {
                  return ServerResponse.badRequest()
                      .contentType(MediaType.APPLICATION_JSON)
                      .body("Invalid query - No content to map to input.");
                }
                body = graphQlObjectMapper.convertValue(node, REQUEST_BODY_TYPE);
              }
              if (body.get("operationName") != null
                  && !(body.get("operationName") instanceof String)) {
                return ServerResponse.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("Invalid GraphQL request - operationName must be a String");
              }
              if (!(body.get("query") instanceof String query) || query.isBlank()) {
                return ServerResponse.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(EMPTY_QUERY_RESPONSE);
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
                .and(RequestPredicates.methods(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST)),
            request ->
                ServerResponse.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(
                        dgsQueryExecutor
                            .execute(IntrospectionQuery.INTROSPECTION_QUERY)
                            .toSpecification()))
        .filter(
            (request, next) -> {
              List<MediaType> accept;
              try {
                accept = request.headers().accept();
              } catch (InvalidMediaTypeException e) {
                return ServerResponse.status(HttpStatus.NOT_ACCEPTABLE).build();
              }
              return accept.isEmpty()
                      || accept.stream().anyMatch(MediaType.APPLICATION_JSON::isCompatibleWith)
                  ? next.handle(request)
                  : ServerResponse.status(HttpStatus.NOT_ACCEPTABLE).build();
            })
        .build();
  }
}
