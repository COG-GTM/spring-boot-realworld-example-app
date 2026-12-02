package io.spring.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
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

public class JwtTokenFilterTest {
  private JwtTokenFilter filter;
  private UserRepository userRepository;
  private JwtService jwtService;
  private User user;

  @BeforeEach
  public void setUp() {
    SecurityContextHolder.clearContext();
    userRepository = mock(UserRepository.class);
    jwtService = mock(JwtService.class);
    filter = new JwtTokenFilter();
    ReflectionTestUtils.setField(filter, "userRepository", userRepository);
    ReflectionTestUtils.setField(filter, "jwtService", jwtService);
    user = new User("john@jacob.com", "johnjacob", "123", "", "");
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_authenticate_user_with_valid_token() throws Exception {
    when(jwtService.getSubFromToken("abc")).thenReturn(Optional.of(user.getId()));
    when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("Token abc"), new MockHttpServletResponse(), chain);

    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    assertNotNull(authentication);
    assertSame(user, authentication.getPrincipal());
    assertNull(authentication.getCredentials());
    assertEquals(0, authentication.getAuthorities().size());
    assertNotNull(authentication.getDetails());
    assertNotNull(chain.getRequest());
  }

  @Test
  public void should_continue_chain_without_authentication_when_header_missing() throws Exception {
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

    assertNull(SecurityContextHolder.getContext().getAuthentication());
    assertNotNull(chain.getRequest());
    verify(jwtService, never()).getSubFromToken(anyString());
  }

  @Test
  public void should_ignore_header_without_scheme_and_token() throws Exception {
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("abc"), new MockHttpServletResponse(), chain);

    assertNull(SecurityContextHolder.getContext().getAuthentication());
    assertNotNull(chain.getRequest());
    verify(jwtService, never()).getSubFromToken(anyString());
  }

  @Test
  public void should_not_authenticate_with_invalid_token() throws Exception {
    when(jwtService.getSubFromToken("bad")).thenReturn(Optional.empty());
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("Token bad"), new MockHttpServletResponse(), chain);

    assertNull(SecurityContextHolder.getContext().getAuthentication());
    assertNotNull(chain.getRequest());
    verify(userRepository, never()).findById(any());
  }

  @Test
  public void should_not_authenticate_when_user_not_found() throws Exception {
    when(jwtService.getSubFromToken("abc")).thenReturn(Optional.of("missing"));
    when(userRepository.findById("missing")).thenReturn(Optional.empty());
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request("Token abc"), new MockHttpServletResponse(), chain);

    assertNull(SecurityContextHolder.getContext().getAuthentication());
    assertNotNull(chain.getRequest());
  }

  @Test
  public void should_not_override_existing_authentication() throws Exception {
    Authentication existing = new UsernamePasswordAuthenticationToken("someone", null);
    SecurityContextHolder.getContext().setAuthentication(existing);
    when(jwtService.getSubFromToken("abc")).thenReturn(Optional.of(user.getId()));

    filter.doFilter(request("Token abc"), new MockHttpServletResponse(), new MockFilterChain());

    assertSame(existing, SecurityContextHolder.getContext().getAuthentication());
    verify(userRepository, never()).findById(any());
  }

  private MockHttpServletRequest request(String authorization) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", authorization);
    return request;
  }
}
