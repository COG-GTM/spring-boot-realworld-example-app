package io.spring.api.security;

import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import io.spring.FakeOidcProvider;
import java.util.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

public class OidcJwtDecoderTest {
  private static final String CLIENT_ID = "conduit";

  private FakeOidcProvider provider;
  private JwtDecoder decoder;

  @BeforeEach
  public void setUp() throws Exception {
    provider = new FakeOidcProvider();
    decoder = new WebSecurityConfig().jwtDecoder(provider.issuer(), CLIENT_ID);
  }

  @AfterEach
  public void tearDown() {
    provider.close();
  }

  private JWTClaimsSet.Builder claims() {
    return new JWTClaimsSet.Builder()
        .issuer(provider.issuer())
        .subject("idp-subject")
        .audience(CLIENT_ID)
        .claim("email", "a@b.com")
        .issueTime(new Date())
        .expirationTime(new Date(System.currentTimeMillis() + 60_000));
  }

  @Test
  public void should_decode_token_signed_by_issuer_for_this_client() throws Exception {
    Jwt jwt = decoder.decode(provider.sign(claims().build()));

    Assertions.assertEquals("idp-subject", jwt.getSubject());
    Assertions.assertEquals("a@b.com", jwt.getClaimAsString("email"));
  }

  @Test
  public void should_reject_token_issued_for_another_client() throws Exception {
    String token = provider.sign(claims().audience("other").claim("azp", "other").build());

    Assertions.assertThrows(JwtValidationException.class, () -> decoder.decode(token));
  }

  @Test
  public void should_reject_token_from_another_issuer() throws Exception {
    String token = provider.sign(claims().issuer("https://evil.example.com").build());

    Assertions.assertThrows(JwtValidationException.class, () -> decoder.decode(token));
  }

  @Test
  public void should_reject_expired_token() throws Exception {
    String token =
        provider.sign(
            claims()
                .issueTime(new Date(System.currentTimeMillis() - 3_600_000))
                .expirationTime(new Date(System.currentTimeMillis() - 600_000))
                .build());

    Assertions.assertThrows(JwtValidationException.class, () -> decoder.decode(token));
  }

  @Test
  public void should_reject_token_signed_with_unknown_key() throws Exception {
    RSAKey foreignKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
    String token = FakeOidcProvider.sign(claims().build(), foreignKey);

    Assertions.assertThrows(BadJwtException.class, () -> decoder.decode(token));
  }

  @Test
  public void should_defer_provider_discovery_until_first_token() throws Exception {
    Assertions.assertEquals(0, provider.discoveryRequests());

    decoder.decode(provider.sign(claims().build()));
    decoder.decode(provider.sign(claims().build()));

    Assertions.assertEquals(1, provider.discoveryRequests());
  }
}
