package io.spring.graphql;

import io.spring.api.security.OidcUserAuthenticationToken;
import io.spring.core.user.User;
import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

public class SecurityUtilTest {

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_return_user_of_oidc_authentication() {
    User user = new User("a@b.com", "ab", "", "", "");
    Jwt jwt =
        Jwt.withTokenValue("t")
            .header("alg", "RS256")
            .subject("idp-subject")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    OidcUserAuthenticationToken authentication = new OidcUserAuthenticationToken(jwt, user);
    SecurityContextHolder.getContext().setAuthentication(authentication);

    Assertions.assertEquals(Optional.of(authentication), SecurityUtil.getCurrentAuthentication());
    Assertions.assertEquals(Optional.of(user), SecurityUtil.getCurrentUser());
  }

  @Test
  public void should_return_empty_without_authentication() {
    Assertions.assertFalse(SecurityUtil.getCurrentAuthentication().isPresent());
    Assertions.assertFalse(SecurityUtil.getCurrentUser().isPresent());
  }

  @Test
  public void should_return_empty_for_anonymous_authentication() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

    Assertions.assertFalse(SecurityUtil.getCurrentUser().isPresent());
  }

  @Test
  public void should_return_empty_for_non_oidc_authentication() {
    User user = new User("a@b.com", "ab", "", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, Collections.emptyList()));

    Assertions.assertFalse(SecurityUtil.getCurrentUser().isPresent());
  }
}
