package io.spring.api.security;

import io.spring.core.user.UserRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** Maps the verified {@code email} claim of an OIDC token to the local user profile. */
public class OidcUserAuthenticationConverter
    implements Converter<Jwt, AbstractAuthenticationToken> {
  private final UserRepository userRepository;

  public OidcUserAuthenticationConverter(UserRepository userRepository) {
    this.userRepository = userRepository;
  }

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    String email = jwt.getClaimAsString("email");
    if (email == null || Boolean.FALSE.equals(jwt.getClaimAsBoolean("email_verified"))) {
      throw new InvalidBearerTokenException("Token has no verified email claim");
    }
    return userRepository
        .findByEmail(email)
        .map(user -> new OidcUserAuthenticationToken(jwt, user))
        .orElseThrow(() -> new InvalidBearerTokenException("No user registered for token"));
  }
}
