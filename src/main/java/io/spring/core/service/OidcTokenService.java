package io.spring.core.service;

import java.util.Optional;

public interface OidcTokenService {
  /** Exchanges user credentials at the OIDC provider for an access token. */
  Optional<String> passwordGrant(String email, String password);
}
