package io.spring.graphql;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import graphql.execution.DataFetcherResult;
import io.spring.api.exception.InvalidAuthenticationException;
import io.spring.api.security.OidcUserAuthenticationToken;
import io.spring.application.user.RegisterParam;
import io.spring.application.user.UpdateUserCommand;
import io.spring.application.user.UserService;
import io.spring.core.service.OidcTokenService;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import io.spring.graphql.types.CreateUserInput;
import io.spring.graphql.types.UpdateUserInput;
import io.spring.graphql.types.UserPayload;
import io.spring.graphql.types.UserResult;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

public class UserMutationTest {
  private UserRepository userRepository;
  private OidcTokenService oidcTokenService;
  private UserService userService;
  private UserMutation userMutation;
  private User user;

  @BeforeEach
  public void setUp() {
    userRepository = mock(UserRepository.class);
    oidcTokenService = mock(OidcTokenService.class);
    userService = mock(UserService.class);
    userMutation = new UserMutation(userRepository, oidcTokenService, userService);
    user = new User("a@b.com", "ab", "", "", "");
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_login_with_provider_token() {
    when(oidcTokenService.passwordGrant("a@b.com", "secret")).thenReturn(Optional.of("idp-token"));
    when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));

    DataFetcherResult<UserPayload> result = userMutation.login("secret", "a@b.com");

    Assertions.assertEquals(new UserPayloadContext(user, "idp-token"), result.getLocalContext());
  }

  @Test
  public void should_fail_login_when_provider_rejects_credentials() {
    when(oidcTokenService.passwordGrant("a@b.com", "wrong")).thenReturn(Optional.empty());
    when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));

    Assertions.assertThrows(
        InvalidAuthenticationException.class, () -> userMutation.login("wrong", "a@b.com"));
  }

  @Test
  public void should_fail_login_when_user_is_not_registered_locally() {
    when(oidcTokenService.passwordGrant("a@b.com", "secret")).thenReturn(Optional.of("idp-token"));
    when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.empty());

    Assertions.assertThrows(
        InvalidAuthenticationException.class, () -> userMutation.login("secret", "a@b.com"));
  }

  @Test
  public void should_create_user_with_provider_token() {
    when(oidcTokenService.passwordGrant("a@b.com", "secret")).thenReturn(Optional.of("idp-token"));
    when(userService.createUser(any(RegisterParam.class))).thenReturn(user);

    DataFetcherResult<UserResult> result =
        userMutation.createUser(
            CreateUserInput.newBuilder()
                .email("a@b.com")
                .username("ab")
                .password("secret")
                .build());

    Assertions.assertEquals(new UserPayloadContext(user, "idp-token"), result.getLocalContext());
  }

  @Test
  public void should_not_create_user_when_provider_rejects_credentials() {
    when(oidcTokenService.passwordGrant("a@b.com", "secret")).thenReturn(Optional.empty());

    Assertions.assertThrows(
        InvalidAuthenticationException.class,
        () ->
            userMutation.createUser(
                CreateUserInput.newBuilder()
                    .email("a@b.com")
                    .username("ab")
                    .password("secret")
                    .build()));
    verify(userService, never()).createUser(any());
  }

  @Test
  public void should_update_user_and_return_current_bearer_token() {
    Jwt jwt =
        Jwt.withTokenValue("bearer-token")
            .header("alg", "RS256")
            .subject("idp-subject")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new OidcUserAuthenticationToken(jwt, user));

    DataFetcherResult<UserPayload> result =
        userMutation.updateUser(UpdateUserInput.newBuilder().bio("new bio").build());

    Assertions.assertEquals(new UserPayloadContext(user, "bearer-token"), result.getLocalContext());
    verify(userService).updateUser(any(UpdateUserCommand.class));
  }

  @Test
  public void should_not_update_user_without_oidc_authentication() {
    Assertions.assertNull(
        userMutation.updateUser(UpdateUserInput.newBuilder().bio("new bio").build()));
    verify(userService, never()).updateUser(any());
  }
}
