package io.spring.infrastructure.service;

import io.spring.core.service.OidcTokenService;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.endpoint.DefaultPasswordTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2PasswordGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;

@Component
public class OidcPasswordGrantTokenService implements OidcTokenService {
  private final String issuer;
  private final String clientId;
  private final String clientSecret;
  private final DefaultPasswordTokenResponseClient tokenClient =
      new DefaultPasswordTokenResponseClient();
  private volatile ClientRegistration registration;

  public OidcPasswordGrantTokenService(
      @Value("${oidc.issuer}") String issuer,
      @Value("${oidc.client-id}") String clientId,
      @Value("${oidc.client-secret}") String clientSecret) {
    this.issuer = issuer;
    this.clientId = clientId;
    this.clientSecret = clientSecret;
  }

  @Override
  public Optional<String> passwordGrant(String email, String password) {
    try {
      return Optional.of(
          tokenClient
              .getTokenResponse(new OAuth2PasswordGrantRequest(registration(), email, password))
              .getAccessToken()
              .getTokenValue());
    } catch (OAuth2AuthorizationException e) {
      return Optional.empty();
    }
  }

  private ClientRegistration registration() {
    if (registration == null) {
      registration =
          ClientRegistrations.fromOidcIssuerLocation(issuer)
              .registrationId("oidc")
              .clientId(clientId)
              .clientSecret(clientSecret)
              .authorizationGrantType(AuthorizationGrantType.PASSWORD)
              .scope("openid", "profile", "email")
              .build();
    }
    return registration;
  }
}
