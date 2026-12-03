package io.spring.infrastructure.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DefaultJwtServiceTest {

  private JwtService jwtService;

  @BeforeEach
  public void setUp() {
    jwtService =
        new DefaultJwtService("123123123123123123123123123123123123123123123123123123123123", 3600);
  }

  @Test
  public void should_generate_and_parse_token() {
    User user = new User("email@email.com", "username", "123", "", "");
    String token = jwtService.toToken(user);
    Assertions.assertNotNull(token);
    Optional<String> optional = jwtService.getSubFromToken(token);
    Assertions.assertTrue(optional.isPresent());
    Assertions.assertEquals(optional.get(), user.getId());
  }

  @Test
  public void should_get_null_with_wrong_jwt() {
    Optional<String> optional = jwtService.getSubFromToken("123");
    Assertions.assertFalse(optional.isPresent());
  }

  @Test
  public void should_get_null_with_expired_jwt() {
    String token =
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJhaXNlbnNpeSIsImV4cCI6MTUwMjE2MTIwNH0.SJB-U60WzxLYNomqLo4G3v3LzFxJKuVrIud8D8Lz3-mgpo9pN1i7C8ikU_jQPJGm8HsC1CquGMI-rSuM7j6LDA";
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_token_signed_by_another_key() {
    JwtService otherService =
        new DefaultJwtService("456456456456456456456456456456456456456456456456456456456456", 3600);
    String token = otherService.toToken(new User("email@email.com", "username", "123", "", ""));
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_reject_secret_shorter_than_256_bits() {
    Assertions.assertThrows(WeakKeyException.class, () -> new DefaultJwtService("short", 3600));
  }

  @Test
  public void should_sign_with_hs512_for_512_bit_secret() {
    String secret = "a".repeat(64);
    String token =
        new DefaultJwtService(secret, 3600)
            .toToken(new User("email@email.com", "username", "123", "", ""));
    String algorithm =
        Jwts.parser()
            .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
            .build()
            .parseSignedClaims(token)
            .getHeader()
            .getAlgorithm();
    Assertions.assertEquals("HS512", algorithm);
  }

  @Test
  public void should_accept_token_signed_with_legacy_hs512_key() {
    String secret = "b".repeat(64);
    String legacyToken =
        Jwts.builder()
            .subject("legacy-user")
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .signWith(new SecretKeySpec(secret.getBytes(), "HmacSHA512"), Jwts.SIG.HS512)
            .compact();
    Optional<String> sub = new DefaultJwtService(secret, 3600).getSubFromToken(legacyToken);
    Assertions.assertEquals(Optional.of("legacy-user"), sub);
  }
}
