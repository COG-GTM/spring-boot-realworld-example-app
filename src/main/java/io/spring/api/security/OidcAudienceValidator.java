package io.spring.api.security;

import java.util.List;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Accepts tokens issued to this client: {@code aud} contains the client id, or {@code azp} is it.
 */
public class OidcAudienceValidator implements OAuth2TokenValidator<Jwt> {
  private final String clientId;

  public OidcAudienceValidator(String clientId) {
    this.clientId = clientId;
  }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt jwt) {
    List<String> audience = jwt.getAudience();
    if ((audience != null && audience.contains(clientId))
        || clientId.equals(jwt.getClaimAsString("azp"))) {
      return OAuth2TokenValidatorResult.success();
    }
    return OAuth2TokenValidatorResult.failure(
        new OAuth2Error(
            OAuth2ErrorCodes.INVALID_TOKEN, "The token was not issued for this client", null));
  }
}
