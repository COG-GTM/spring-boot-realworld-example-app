package io.spring.api;

import static io.restassured.module.mockmvc.RestAssuredMockMvc.given;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.core.IsEqual.equalTo;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.module.mockmvc.response.MockMvcResponse;
import io.restassured.module.mockmvc.specification.MockMvcRequestSpecification;
import io.spring.JacksonCustomizations;
import io.spring.api.security.WebSecurityConfig;
import io.spring.application.TagsQueryService;
import io.spring.application.UserQueryService;
import io.spring.application.data.UserData;
import io.spring.application.user.UserService;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.mybatis.readservice.UserReadService;
import java.net.URI;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({UsersApi.class, TagsApi.class})
@TestPropertySource(properties = "rate-limit.period=1h")
@Import({
  WebSecurityConfig.class,
  UserQueryService.class,
  BCryptPasswordEncoder.class,
  JacksonCustomizations.class
})
public class RateLimitingFilterTest {
  private static final int AUTH_LIMIT = 5;
  private static final int DEFAULT_LIMIT = 100;

  @Autowired private MockMvc mvc;

  @Autowired private PasswordEncoder passwordEncoder;

  @MockBean private UserRepository userRepository;

  @MockBean private JwtService jwtService;

  @MockBean private UserReadService userReadService;

  @MockBean private UserService userService;

  @MockBean private TagsQueryService tagsQueryService;

  private final String email = "john@jacob.com";
  private final String password = "123";

  // A 1h period keeps tokens from refilling mid-burst. Buckets live in the filter bean, which is
  // shared by every test in this context, so each test
  // uses its own client addresses.
  @BeforeEach
  public void setUp() {
    RestAssuredMockMvc.mockMvc(mvc);

    User user = new User(email, "johnjacob", passwordEncoder.encode(password), "", "");
    UserData userData = new UserData(user.getId(), email, "johnjacob", "", "");
    when(userRepository.findByEmail(eq(email))).thenReturn(Optional.of(user));
    when(userReadService.findById(eq(user.getId()))).thenReturn(userData);
    when(jwtService.toToken(any())).thenReturn("123");
    when(jwtService.getSubFromToken(eq("valid-token"))).thenReturn(Optional.of(user.getId()));
    when(tagsQueryService.allTags()).thenReturn(Arrays.asList("java", "spring"));
  }

  @Test
  public void should_return_429_after_login_limit_is_exhausted() {
    String ip = "10.0.0.1";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(ip)
          .then()
          .statusCode(200)
          .header("X-Rate-Limit-Remaining", String.valueOf(AUTH_LIMIT - 1 - i));
    }

    login(ip)
        .prettyPeek()
        .then()
        .statusCode(429)
        .contentType("application/json")
        .header("X-Rate-Limit-Remaining", equalTo("0"))
        .body("errors.'rate limit'[0]", startsWith("exceeded, retry in "));
  }

  @Test
  public void should_send_positive_retry_after_seconds() {
    String ip = "10.0.0.2";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(ip).then().statusCode(200);
    }

    String retryAfter = login(ip).then().statusCode(429).extract().header("Retry-After");
    long seconds = Long.parseLong(retryAfter);
    assertTrue(seconds >= 1 && seconds <= 3600, retryAfter);
  }

  @Test
  public void should_key_login_by_ip_even_with_a_token() {
    String ip = "10.0.0.3";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(ip).then().statusCode(200);
    }

    given()
        .postProcessors(
            request -> {
              request.setRemoteAddr(ip);
              return request;
            })
        .header("Authorization", "Token valid-token")
        .contentType("application/json")
        .body(loginBody())
        .when()
        .post("/users/login")
        .then()
        .statusCode(429);
  }

  @Test
  public void should_apply_login_limit_to_encoded_and_variant_paths() throws Exception {
    String ip = "10.0.0.4";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(ip).then().statusCode(200);
    }

    for (String path : Arrays.asList("/us%65rs/login", "/users/login/")) {
      mvc.perform(
              post(URI.create(path))
                  .with(
                      request -> {
                        request.setRemoteAddr(ip);
                        return request;
                      })
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"user\":{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}}"))
          .andExpect(status().isTooManyRequests());
    }
  }

  @Test
  public void should_keep_independent_buckets_per_ip() {
    String exhausted = "10.0.1.1";
    String other = "10.0.1.2";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(exhausted).then().statusCode(200);
    }
    login(exhausted).then().statusCode(429);

    login(other).then().statusCode(200);
  }

  @Test
  public void should_keep_strict_and_default_buckets_separate() {
    String ip = "10.0.2.1";
    for (int i = 0; i < AUTH_LIMIT; i++) {
      login(ip).then().statusCode(200);
    }
    login(ip).then().statusCode(429);

    tags(ip, null).then().statusCode(200);
  }

  @Test
  public void should_apply_moderate_limit_to_other_endpoints() {
    String ip = "10.0.3.1";
    for (int i = 0; i < DEFAULT_LIMIT; i++) {
      tags(ip, null).then().statusCode(200);
    }

    tags(ip, null).then().statusCode(429).body("errors.'rate limit'[0]", startsWith("exceeded"));
    tags("10.0.3.2", null).then().statusCode(200);
  }

  @Test
  public void should_key_authenticated_requests_by_user_instead_of_ip() {
    for (int i = 0; i < DEFAULT_LIMIT; i++) {
      tags("10.0.4." + (i % 50), "valid-token").then().statusCode(200);
    }

    tags("10.0.4.200", "valid-token").then().statusCode(429);
    tags("10.0.4.200", null).then().statusCode(200);
  }

  private Map<String, Object> loginBody() {
    Map<String, Object> user = new HashMap<>();
    user.put("email", email);
    user.put("password", password);
    Map<String, Object> body = new HashMap<>();
    body.put("user", user);
    return body;
  }

  private MockMvcResponse login(String ip) {
    return given()
        .postProcessors(
            request -> {
              request.setRemoteAddr(ip);
              return request;
            })
        .contentType("application/json")
        .body(loginBody())
        .when()
        .post("/users/login");
  }

  private MockMvcResponse tags(String ip, String token) {
    MockMvcRequestSpecification spec =
        given()
            .postProcessors(
                request -> {
                  request.setRemoteAddr(ip);
                  return request;
                });
    if (token != null) {
      spec = spec.header("Authorization", "Token " + token);
    }
    return spec.when().get("/tags");
  }
}
