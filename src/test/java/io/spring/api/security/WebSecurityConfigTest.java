package io.spring.api.security;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = WebSecurityConfigTest.SecuredRoutesController.class)
@Import({WebSecurityConfig.class, WebSecurityConfigTest.SecuredRoutesController.class})
public class WebSecurityConfigTest {
  @Autowired private MockMvc mvc;

  @Autowired private PasswordEncoder passwordEncoder;

  @MockBean private UserRepository userRepository;

  @MockBean private JwtService jwtService;

  private static final String TOKEN = "Token valid";

  @BeforeEach
  public void setUp() {
    User user = new User("john@jacob.com", "johnjacob", "123", "", "");
    when(jwtService.getSubFromToken(eq("valid"))).thenReturn(Optional.of(user.getId()));
    when(userRepository.findById(eq(user.getId()))).thenReturn(Optional.of(user));
  }

  @Test
  public void should_permit_anonymous_reads_of_public_resources() throws Exception {
    mvc.perform(get("/articles")).andExpect(status().isOk());
    mvc.perform(get("/articles/some-slug")).andExpect(status().isOk());
    mvc.perform(get("/articles/some-slug/comments")).andExpect(status().isOk());
    mvc.perform(get("/profiles/johnjacob")).andExpect(status().isOk());
    mvc.perform(get("/tags")).andExpect(status().isOk());
  }

  @Test
  public void should_permit_anonymous_registration_and_login_without_csrf() throws Exception {
    mvc.perform(post("/users")).andExpect(status().isOk());
    mvc.perform(post("/users/login")).andExpect(status().isOk());
  }

  @Test
  public void should_permit_graphql_endpoints_anonymously() throws Exception {
    mvc.perform(post("/graphql")).andExpect(status().isOk());
    mvc.perform(get("/graphiql")).andExpect(status().isOk());
  }

  @Test
  public void should_require_authentication_for_feed_even_though_articles_are_public()
      throws Exception {
    mvc.perform(get("/articles/feed")).andExpect(status().isUnauthorized());
    mvc.perform(get("/articles/feed").header("Authorization", TOKEN)).andExpect(status().isOk());
  }

  @Test
  public void should_return_401_for_anonymous_writes_and_private_reads() throws Exception {
    mvc.perform(post("/articles")).andExpect(status().isUnauthorized());
    mvc.perform(delete("/articles/some-slug")).andExpect(status().isUnauthorized());
    mvc.perform(get("/user")).andExpect(status().isUnauthorized());
    mvc.perform(put("/user")).andExpect(status().isUnauthorized());
  }

  @Test
  public void should_return_401_for_invalid_token() throws Exception {
    mvc.perform(post("/articles").header("Authorization", "Token invalid"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  public void should_allow_authenticated_writes_with_valid_token() throws Exception {
    mvc.perform(post("/articles").header("Authorization", TOKEN)).andExpect(status().isOk());
    mvc.perform(delete("/articles/some-slug").header("Authorization", TOKEN))
        .andExpect(status().isOk());
    mvc.perform(get("/user").header("Authorization", TOKEN)).andExpect(status().isOk());
  }

  @Test
  public void should_allow_cors_preflight_without_authentication() throws Exception {
    mvc.perform(
            options("/articles")
                .header("Origin", "http://example.com")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "*"))
        .andExpect(header().exists("Access-Control-Allow-Methods"));
  }

  @Test
  public void should_reject_cors_preflight_with_disallowed_header() throws Exception {
    mvc.perform(
            options("/articles")
                .header("Origin", "http://example.com")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-Not-Allowed"))
        .andExpect(status().isForbidden());
  }

  @Test
  public void should_not_create_http_session() throws Exception {
    MvcResult result =
        mvc.perform(get("/user").header("Authorization", TOKEN))
            .andExpect(status().isOk())
            .andReturn();
    assertNull(result.getRequest().getSession(false));
  }

  @Test
  public void should_not_create_http_session_for_denied_request() throws Exception {
    MvcResult result =
        mvc.perform(get("/user").accept(MediaType.TEXT_HTML))
            .andExpect(status().isUnauthorized())
            .andReturn();
    assertNull(result.getRequest().getSession(false));
  }

  @Test
  public void should_expose_bcrypt_password_encoder() {
    String encoded = passwordEncoder.encode("secret");
    assertTrue(encoded.startsWith("$2"));
    assertTrue(passwordEncoder.matches("secret", encoded));
  }

  @RestController
  static class SecuredRoutesController {
    @GetMapping({"/articles", "/articles/feed", "/articles/{slug}", "/articles/{slug}/comments"})
    public String articles() {
      return "ok";
    }

    @PostMapping("/articles")
    public String createArticle() {
      return "ok";
    }

    @DeleteMapping("/articles/{slug}")
    public String deleteArticle() {
      return "ok";
    }

    @GetMapping("/profiles/{username}")
    public String profile() {
      return "ok";
    }

    @GetMapping("/tags")
    public String tags() {
      return "ok";
    }

    @PostMapping({"/users", "/users/login"})
    public String users() {
      return "ok";
    }

    @GetMapping("/user")
    public String currentUser() {
      return "ok";
    }

    @PutMapping("/user")
    public String updateUser() {
      return "ok";
    }

    @PostMapping("/graphql")
    public String graphql() {
      return "ok";
    }

    @GetMapping("/graphiql")
    public String graphiql() {
      return "ok";
    }
  }
}
