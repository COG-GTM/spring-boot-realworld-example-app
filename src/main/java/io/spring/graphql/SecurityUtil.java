package io.spring.graphql;

import io.spring.api.security.OidcUserAuthenticationToken;
import io.spring.core.user.User;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContextHolder;

public class SecurityUtil {
  public static Optional<OidcUserAuthenticationToken> getCurrentAuthentication() {
    return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
        .filter(OidcUserAuthenticationToken.class::isInstance)
        .map(OidcUserAuthenticationToken.class::cast);
  }

  public static Optional<User> getCurrentUser() {
    return getCurrentAuthentication().map(auth -> (User) auth.getPrincipal());
  }
}
