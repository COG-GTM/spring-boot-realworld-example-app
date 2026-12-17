package io.spring.infrastructure.service;

import io.spring.FakeOidcProvider;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class OidcPasswordGrantTokenServiceTest {
  private FakeOidcProvider provider;
  private OidcPasswordGrantTokenService tokenService;

  @BeforeEach
  public void setUp() throws Exception {
    provider = new FakeOidcProvider();
    tokenService = new OidcPasswordGrantTokenService(provider.issuer(), "conduit", "client-secret");
  }

  @AfterEach
  public void tearDown() {
    provider.close();
  }

  @Test
  public void should_return_access_token_issued_by_provider() {
    provider.respondToTokenRequests(
        200, "{\"access_token\":\"idp-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");

    Optional<String> token = tokenService.passwordGrant("a@b.com", "secret");

    Assertions.assertEquals(Optional.of("idp-token"), token);
    String body = provider.tokenRequestBodies().get(0);
    Assertions.assertTrue(body.contains("grant_type=password"));
    Assertions.assertTrue(body.contains("username=a%40b.com"));
    Assertions.assertTrue(body.contains("password=secret"));
    String expectedAuthorization =
        "Basic "
            + Base64.getEncoder()
                .encodeToString("conduit:client-secret".getBytes(StandardCharsets.UTF_8));
    Assertions.assertEquals(expectedAuthorization, provider.tokenRequestAuthorizations().get(0));
  }

  @Test
  public void should_return_empty_when_provider_rejects_credentials() {
    provider.respondToTokenRequests(
        400, "{\"error\":\"invalid_grant\",\"error_description\":\"bad credentials\"}");

    Assertions.assertFalse(tokenService.passwordGrant("a@b.com", "wrong").isPresent());
  }

  @Test
  public void should_discover_provider_configuration_once() {
    provider.respondToTokenRequests(
        200, "{\"access_token\":\"idp-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");
    Assertions.assertEquals(0, provider.discoveryRequests());

    tokenService.passwordGrant("a@b.com", "secret");
    tokenService.passwordGrant("a@b.com", "secret");

    Assertions.assertEquals(1, provider.discoveryRequests());
    Assertions.assertEquals(2, provider.tokenRequestBodies().size());
  }
}
