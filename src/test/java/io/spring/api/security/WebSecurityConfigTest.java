package io.spring.api.security;

import static io.restassured.module.mockmvc.RestAssuredMockMvc.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.spring.JacksonCustomizations;
import io.spring.api.TagsApi;
import io.spring.application.TagsQueryService;
import io.spring.core.service.JwtService;
import io.spring.core.user.UserRepository;
import java.util.Arrays;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(TagsApi.class)
@Import({WebSecurityConfig.class, JacksonCustomizations.class})
public class WebSecurityConfigTest {
  @MockBean private TagsQueryService tagsQueryService;

  @MockBean private UserRepository userRepository;

  @MockBean private JwtService jwtService;

  @Autowired private MockMvc mvc;

  @BeforeEach
  public void setUp() {
    RestAssuredMockMvc.mockMvc(mvc);
    Mockito.when(tagsQueryService.allTags()).thenReturn(Arrays.asList("java", "spring"));
  }

  @Test
  public void should_permit_anonymous_get_tags() {
    RestAssuredMockMvc.when().get("/tags").then().statusCode(200).body("tags[0]", equalTo("java"));
  }

  @Test
  public void should_return_401_for_protected_endpoint_without_token() {
    RestAssuredMockMvc.when().post("/articles").then().statusCode(401);
  }

  @Test
  public void should_permit_cors_preflight_without_token() {
    given()
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "Authorization,Content-Type")
        .when()
        .options("/articles")
        .then()
        .statusCode(200)
        .header("Access-Control-Allow-Origin", equalTo("*"))
        .header("Access-Control-Allow-Headers", containsString("Authorization"))
        .header("Access-Control-Allow-Headers", containsString("Content-Type"));
  }

  @Test
  public void should_reject_cors_preflight_for_disallowed_header() {
    given()
        .header("Origin", "http://example.com")
        .header("Access-Control-Request-Method", "POST")
        .header("Access-Control-Request-Headers", "X-Not-Allowed")
        .when()
        .options("/articles")
        .then()
        .statusCode(403);
  }

  @Test
  public void should_not_create_http_session() throws Exception {
    MvcResult result = mvc.perform(get("/tags")).andExpect(status().isOk()).andReturn();
    Assertions.assertNull(result.getRequest().getSession(false));
  }

  @Test
  public void should_not_create_http_session_when_access_is_denied() throws Exception {
    MvcResult result =
        mvc.perform(get("/user")).andExpect(status().isUnauthorized()).andReturn();
    Assertions.assertNull(result.getRequest().getSession(false));
  }
}
