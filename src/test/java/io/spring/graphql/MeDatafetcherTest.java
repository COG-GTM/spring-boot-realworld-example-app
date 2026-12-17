package io.spring.graphql;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import graphql.execution.DataFetcherResult;
import graphql.schema.DataFetchingEnvironment;
import io.spring.api.security.OidcUserAuthenticationToken;
import io.spring.application.UserQueryService;
import io.spring.application.data.UserData;
import io.spring.core.user.User;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

public class MeDatafetcherTest {
  private UserQueryService userQueryService;
  private MeDatafetcher meDatafetcher;
  private User user;

  @BeforeEach
  public void setUp() {
    userQueryService = mock(UserQueryService.class);
    meDatafetcher = new MeDatafetcher(userQueryService);
    user = new User("a@b.com", "ab", "", "", "");
  }

  @AfterEach
  public void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  public void should_return_user_payload_with_token_from_context() {
    DataFetchingEnvironment environment = mock(DataFetchingEnvironment.class);
    when(environment.getLocalContext()).thenReturn(new UserPayloadContext(user, "idp-token"));

    DataFetcherResult<io.spring.graphql.types.User> result =
        meDatafetcher.getUserPayloadUser(environment);

    Assertions.assertEquals("a@b.com", result.getData().getEmail());
    Assertions.assertEquals("ab", result.getData().getUsername());
    Assertions.assertEquals("idp-token", result.getData().getToken());
    Assertions.assertSame(user, result.getLocalContext());
  }

  @Test
  public void should_return_current_user_with_request_token() {
    Jwt jwt =
        Jwt.withTokenValue("idp-token")
            .header("alg", "RS256")
            .subject("idp-subject")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new OidcUserAuthenticationToken(jwt, user));
    when(userQueryService.findById(user.getId()))
        .thenReturn(Optional.of(new UserData(user.getId(), "a@b.com", "ab", "", "")));

    DataFetcherResult<io.spring.graphql.types.User> result =
        meDatafetcher.getMe("Bearer idp-token", mock(DataFetchingEnvironment.class));

    Assertions.assertEquals("a@b.com", result.getData().getEmail());
    Assertions.assertEquals("idp-token", result.getData().getToken());
  }

  @Test
  public void should_return_null_without_oidc_authentication() {
    Assertions.assertNull(
        meDatafetcher.getMe("Token whatever", mock(DataFetchingEnvironment.class)));
  }
}
