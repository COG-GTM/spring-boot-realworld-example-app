package io.spring.api;

import static io.restassured.module.mockmvc.RestAssuredMockMvc.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.core.IsEqual.equalTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.spring.JacksonCustomizations;
import io.spring.api.security.WebSecurityConfig;
import io.spring.application.ArticleQueryService;
import io.spring.application.TagsQueryService;
import io.spring.application.article.ArticleCommandService;
import io.spring.core.article.ArticleRepository;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({ArticlesApi.class, TagsApi.class})
@Import({WebSecurityConfig.class, JacksonCustomizations.class})
public class SecurityRulesTest extends TestWithCurrentUser {
  @Autowired private MockMvc mvc;

  @MockBean private ArticleQueryService articleQueryService;

  @MockBean private ArticleCommandService articleCommandService;

  @MockBean private ArticleRepository articleRepository;

  @MockBean private TagsQueryService tagsQueryService;

  @Override
  @BeforeEach
  public void setUp() throws Exception {
    super.setUp();
    RestAssuredMockMvc.mockMvc(mvc);
  }

  @Test
  public void should_allow_anonymous_get_tags() {
    when(tagsQueryService.allTags()).thenReturn(Arrays.asList("java", "spring"));

    RestAssuredMockMvc.when().get("/tags").then().statusCode(200).body("tags[0]", equalTo("java"));
  }

  @Test
  public void should_reject_anonymous_create_article() {
    given()
        .contentType("application/json")
        .body(
            new HashMap<String, Object>() {
              {
                put("article", new HashMap<String, Object>());
              }
            })
        .when()
        .post("/articles")
        .then()
        .statusCode(401);
  }

  @Test
  public void should_allow_cors_preflight_without_authentication() {
    given()
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "Authorization, Content-Type")
        .when()
        .options("/articles")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", "*")
        .header("Access-Control-Allow-Methods", containsString("POST"))
        .header("Access-Control-Allow-Headers", containsString("Authorization"))
        .header("Access-Control-Allow-Headers", containsString("Content-Type"));
  }

  @Test
  public void should_allow_anonymous_non_preflight_options() {
    RestAssuredMockMvc.when().options("/articles").then().statusCode(200);
  }

  @Test
  public void should_reject_feed_with_authorization_header_missing_token() {
    given().header("Authorization", "Token").when().get("/articles/feed").then().statusCode(401);

    verify(jwtService, never()).getSubFromToken(anyString());
  }

  @Test
  public void should_reject_feed_with_unknown_token() {
    when(jwtService.getSubFromToken(eq("unknown"))).thenReturn(Optional.empty());

    given()
        .header("Authorization", "Token unknown")
        .when()
        .get("/articles/feed")
        .then()
        .statusCode(401);

    verify(jwtService).getSubFromToken(eq("unknown"));
    verify(userRepository, never()).findById(anyString());
  }

  @Test
  public void should_reject_feed_when_token_user_no_longer_exists() {
    when(jwtService.getSubFromToken(eq("orphan"))).thenReturn(Optional.of("deleted-user-id"));
    when(userRepository.findById(eq("deleted-user-id"))).thenReturn(Optional.empty());

    given()
        .header("Authorization", "Token orphan")
        .when()
        .get("/articles/feed")
        .then()
        .statusCode(401);

    verify(userRepository).findById(eq("deleted-user-id"));
  }
}
