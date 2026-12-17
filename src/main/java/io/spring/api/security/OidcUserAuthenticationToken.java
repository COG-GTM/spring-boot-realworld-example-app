package io.spring.api.security;

import io.spring.core.user.User;
import java.util.Collections;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** A validated OIDC access token whose principal is the matching local {@link User}. */
public class OidcUserAuthenticationToken extends JwtAuthenticationToken {
  private final User user;

  public OidcUserAuthenticationToken(Jwt jwt, User user) {
    super(jwt, Collections.emptyList(), jwt.getSubject());
    this.user = user;
  }

  @Override
  public Object getPrincipal() {
    return user;
  }
}
