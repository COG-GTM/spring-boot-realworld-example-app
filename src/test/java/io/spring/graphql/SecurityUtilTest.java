package io.spring.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.spring.core.user.User;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

// Covers SecurityUtil.getCurrentUser: anonymous/empty principals resolve to no user, a JWT-style
// authenticated principal resolves to that domain User (how every GraphQL fetcher finds "me").
public class SecurityUtilTest {

  @AfterEach
  public void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void anonymous_authentication_has_no_current_user() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

    assertTrue(SecurityUtil.getCurrentUser().isEmpty());
  }

  @Test
  public void authentication_without_principal_has_no_current_user() {
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(null, null));

    assertTrue(SecurityUtil.getCurrentUser().isEmpty());
  }

  @Test
  public void authenticated_principal_is_returned_as_current_user() {
    User user = new User("a@b.com", "alice", "pw", "", "");
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, Collections.emptyList()));

    assertEquals(Optional.of(user), SecurityUtil.getCurrentUser());
  }
}
