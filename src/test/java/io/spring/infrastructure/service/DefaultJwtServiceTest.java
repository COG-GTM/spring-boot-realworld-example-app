package io.spring.infrastructure.service;

import io.jsonwebtoken.Jwts;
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
  public void should_accept_hs512_token_issued_by_previous_version() {
    String secret =
        "nRvyYC4soFxBdZ-F-5Nnzz5USXstR1YylsTd-mA0aKtI9HUlriGrtkf-TiuDapkLiUCogO3JOK7kwZisrHp6wA";
    String legacyToken =
        Jwts.builder()
            .subject("123")
            .expiration(new Date(System.currentTimeMillis() + 3600_000L))
            .signWith(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"),
                Jwts.SIG.HS512)
            .compact();
    JwtService service = new DefaultJwtService(secret, 3600);
    Assertions.assertEquals(Optional.of("123"), service.getSubFromToken(legacyToken));
  }

  @Test
  public void should_sign_non_ascii_secret_as_utf8() {
    String secret = "été-über-geheimnis-ñandú-日本語-secret-key-1234567890";
    String token =
        Jwts.builder()
            .subject("123")
            .expiration(new Date(System.currentTimeMillis() + 3600_000L))
            .signWith(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"),
                Jwts.SIG.HS256)
            .compact();
    JwtService service = new DefaultJwtService(secret, 3600);
    Assertions.assertEquals(Optional.of("123"), service.getSubFromToken(token));
  }
}
