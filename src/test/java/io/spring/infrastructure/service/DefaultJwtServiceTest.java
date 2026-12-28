package io.spring.infrastructure.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.util.Date;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DefaultJwtServiceTest {
  private static final String SECRET =
      "123123123123123123123123123123123123123123123123123123123123";

  private JwtService jwtService;

  @BeforeEach
  public void setUp() {
    jwtService = new DefaultJwtService(SECRET, 3600);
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
  public void should_set_expiration_from_session_time() {
    User user = new User("email@email.com", "username", "123", "", "");
    long before = System.currentTimeMillis();
    String token = jwtService.toToken(user);
    long after = System.currentTimeMillis();

    Claims claims =
        Jwts.parserBuilder()
            .setSigningKey(
                new SecretKeySpec(SECRET.getBytes(), SignatureAlgorithm.HS512.getJcaName()))
            .build()
            .parseClaimsJws(token)
            .getBody();

    long expiration = claims.getExpiration().getTime();
    Assertions.assertTrue(expiration >= before + 3600 * 1000L - 1000);
    Assertions.assertTrue(expiration <= after + 3600 * 1000L);
  }

  @Test
  public void should_get_null_with_token_signed_by_other_key() {
    User user = new User("email@email.com", "username", "123", "", "");
    String token =
        new DefaultJwtService(
                "456456456456456456456456456456456456456456456456456456456456456456", 3600)
            .toToken(user);

    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_unsigned_token() {
    String token =
        Jwts.builder()
            .setSubject("123")
            .setExpiration(new Date(System.currentTimeMillis() + 3600 * 1000L))
            .compact();

    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_tampered_payload() {
    User user = new User("email@email.com", "username", "123", "", "");
    User other = new User("other@email.com", "other", "123", "", "");
    String[] parts = jwtService.toToken(user).split("\\.");
    String[] otherParts = jwtService.toToken(other).split("\\.");
    String tampered = parts[0] + "." + otherParts[1] + "." + parts[2];

    Assertions.assertFalse(jwtService.getSubFromToken(tampered).isPresent());
  }
}
