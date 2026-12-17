package io.spring.api.security;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

public class BearerTokenResolverTest {
  private final BearerTokenResolver resolver = new WebSecurityConfig().bearerTokenResolver();

  private String resolve(String authorization) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    if (authorization != null) {
      request.addHeader("Authorization", authorization);
    }
    return resolver.resolve(request);
  }

  @Test
  public void should_resolve_token_and_bearer_schemes() {
    Assertions.assertEquals("abc", resolve("Token abc"));
    Assertions.assertEquals("abc", resolve("Bearer abc"));
  }

  @Test
  public void should_match_scheme_case_insensitively_and_trim_value() {
    Assertions.assertEquals("abc", resolve("token abc"));
    Assertions.assertEquals("abc", resolve("BEARER   abc  "));
  }

  @Test
  public void should_ignore_missing_or_unsupported_authorization() {
    Assertions.assertNull(resolve(null));
    Assertions.assertNull(resolve("Basic dXNlcjpwYXNz"));
    Assertions.assertNull(resolve("Token"));
    Assertions.assertNull(resolve("Tokenabc"));
  }
}
