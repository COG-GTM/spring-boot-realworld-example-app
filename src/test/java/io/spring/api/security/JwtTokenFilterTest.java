package io.spring.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.infrastructure.service.DefaultJwtService;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

// Covers JwtTokenFilter: "Authorization: Token <jwt>" authenticates the token's user (README
// "Security"; RealWorld spec auth header); anything else leaves the request anonymous.
public class JwtTokenFilterTest {
  private static final String SECRET =
      "test-secret-test-secret-test-secret-test-secret-test-secret-test-secret-1234";

  private JwtTokenFilter filter;
  private JwtService jwtService;
  private UserRepository userRepository;
  private User user;

  @BeforeEach
  public void setUp() {
    jwtService = new DefaultJwtService(SECRET, 3600);
    userRepository = mock(UserRepository.class);
    user = new User("jane@example.com", "jane", "hash", "", "");
    when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

    filter = new JwtTokenFilter();
    ReflectionTestUtils.setField(filter, "jwtService", jwtService);
    ReflectionTestUtils.setField(filter, "userRepository", userRepository);
    SecurityContextHolder.clearContext();
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private Authentication runFilter(String authorizationHeader) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/user");
    if (authorizationHeader != null) {
      request.addHeader("Authorization", authorizationHeader);
    }
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    assertNotNull(chain.getRequest(), "filter must always pass the request down the chain");
    return SecurityContextHolder.getContext().getAuthentication();
  }

  @Test
  public void valid_token_authenticates_the_token_user() throws Exception {
    Authentication auth = runFilter("Token " + jwtService.toToken(user));

    assertNotNull(auth);
    assertSame(user, auth.getPrincipal());
    assertNull(auth.getCredentials());
    assertEquals(0, auth.getAuthorities().size());
    assertNotNull(auth.getDetails());
  }

  @Test
  public void missing_header_leaves_request_anonymous() throws Exception {
    assertNull(runFilter(null));
  }

  @Test
  public void header_without_token_part_leaves_request_anonymous() throws Exception {
    assertNull(runFilter("Token"));
  }

  @Test
  public void token_signed_with_another_key_is_ignored() throws Exception {
    String forged = new DefaultJwtService(SECRET.replace('t', 'x'), 3600).toToken(user);

    assertNull(runFilter("Token " + forged));
  }

  @Test
  public void expired_token_is_ignored() throws Exception {
    String expired = new DefaultJwtService(SECRET, -60).toToken(user);

    assertNull(runFilter("Token " + expired));
  }

  @Test
  public void token_for_unknown_user_is_ignored() throws Exception {
    User ghost = new User("ghost@example.com", "ghost", "hash", "", "");

    assertNull(runFilter("Token " + jwtService.toToken(ghost)));
  }

  @Test
  public void existing_authentication_is_not_replaced() throws Exception {
    UsernamePasswordAuthenticationToken existing =
        new UsernamePasswordAuthenticationToken("someone-else", null, Collections.emptyList());
    SecurityContextHolder.getContext().setAuthentication(existing);

    assertSame(existing, runFilter("Token " + jwtService.toToken(user)));
  }
}
