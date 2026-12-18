package io.spring.api.security;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

public class OidcAuthenticationTest {
  private static final String CLIENT_ID = "conduit";

  private Jwt.Builder token() {
    return Jwt.withTokenValue("t")
        .header("alg", "RS256")
        .subject("idp-subject")
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(60));
  }

  @Test
  public void should_accept_token_issued_for_client() {
    OidcAudienceValidator validator = new OidcAudienceValidator(CLIENT_ID);
    Assertions.assertFalse(
        validator.validate(token().audience(java.util.List.of(CLIENT_ID)).build()).hasErrors());
    Assertions.assertFalse(validator.validate(token().claim("azp", CLIENT_ID).build()).hasErrors());
  }

  @Test
  public void should_reject_token_issued_for_other_client() {
    OidcAudienceValidator validator = new OidcAudienceValidator(CLIENT_ID);
    Assertions.assertTrue(
        validator
            .validate(token().audience(java.util.List.of("other")).claim("azp", "other").build())
            .hasErrors());
    Assertions.assertTrue(validator.validate(token().build()).hasErrors());
  }

  @Test
  public void should_map_verified_email_claim_to_local_user() {
    UserRepository userRepository = mock(UserRepository.class);
    User user = new User("a@b.com", "ab", "", "", "");
    when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
    OidcUserAuthenticationConverter converter = new OidcUserAuthenticationConverter(userRepository);

    OidcUserAuthenticationToken auth =
        (OidcUserAuthenticationToken)
            converter.convert(
                token().claim("email", "a@b.com").claim("email_verified", true).build());

    Assertions.assertSame(user, auth.getPrincipal());
    Assertions.assertEquals("idp-subject", auth.getName());
    Assertions.assertTrue(auth.isAuthenticated());
  }

  @Test
  public void should_reject_known_email_without_verification_claim() {
    UserRepository userRepository = mock(UserRepository.class);
    User user = new User("a@b.com", "ab", "", "", "");
    when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
    OidcUserAuthenticationConverter converter = new OidcUserAuthenticationConverter(userRepository);

    Assertions.assertThrows(
        InvalidBearerTokenException.class,
        () -> converter.convert(token().claim("email", "a@b.com").build()));
  }

  @Test
  public void should_reject_unverified_missing_or_unknown_email() {
    UserRepository userRepository = mock(UserRepository.class);
    when(userRepository.findByEmail("unknown@b.com")).thenReturn(Optional.empty());
    OidcUserAuthenticationConverter converter = new OidcUserAuthenticationConverter(userRepository);

    Assertions.assertThrows(
        InvalidBearerTokenException.class, () -> converter.convert(token().build()));
    Assertions.assertThrows(
        InvalidBearerTokenException.class,
        () ->
            converter.convert(
                token().claim("email", "a@b.com").claim("email_verified", false).build()));
    Assertions.assertThrows(
        InvalidBearerTokenException.class,
        () ->
            converter.convert(
                token().claim("email", "unknown@b.com").claim("email_verified", true).build()));
  }
}
