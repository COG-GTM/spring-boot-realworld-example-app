package io.spring.infrastructure.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.util.Date;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DefaultJwtServiceTest {

  private static final String SECRET =
      "123123123123123123123123123123123123123123123123123123123123";
  private static final String HS512_SECRET =
      "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz";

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
  public void should_get_null_with_expired_token_signed_by_same_key() {
    JwtService expiredJwtService = new DefaultJwtService(SECRET, -60);
    User user = new User("email@email.com", "username", "123", "", "");
    String token = expiredJwtService.toToken(user);
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_token_signed_by_other_key() {
    JwtService otherJwtService =
        new DefaultJwtService("456456456456456456456456456456456456456456456456456456456456", 3600);
    User user = new User("email@email.com", "username", "123", "", "");
    String token = otherJwtService.toToken(user);
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_unsigned_token() {
    String token =
        Jwts.builder()
            .subject("user-id")
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .compact();
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_reject_secret_shorter_than_256_bits() {
    Assertions.assertThrows(WeakKeyException.class, () -> new DefaultJwtService("too-short", 3600));
  }

  @Test
  public void should_accept_hs512_token_signed_with_configured_secret() {
    String token =
        Jwts.builder()
            .subject("user-id")
            .expiration(new Date(System.currentTimeMillis() + 60_000))
            .signWith(Keys.hmacShaKeyFor(HS512_SECRET.getBytes()), Jwts.SIG.HS512)
            .compact();
    JwtService hs512JwtService = new DefaultJwtService(HS512_SECRET, 3600);
    Assertions.assertEquals(Optional.of("user-id"), hs512JwtService.getSubFromToken(token));
  }

  @Test
  public void should_sign_with_hs512_when_secret_is_at_least_512_bits() {
    JwtService hs512JwtService = new DefaultJwtService(HS512_SECRET, 3600);
    String token = hs512JwtService.toToken(new User("email@email.com", "username", "123", "", ""));
    String header =
        new String(java.util.Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))));
    Assertions.assertTrue(header.contains("\"HS512\""), header);
  }

  @Test
  public void should_accept_hs512_token_issued_by_jjwt_0_11() {
    // Signed by the previous jjwt 0.11.2 DefaultJwtService with the key below; expires in 2100.
    String token =
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0.1bINbtlSnHotNmF0n_7wz5jhYnzx13-HM7EMuCoyro6FGC_1LHP0BibNm-b81XLS88V5DA0Soee5vd6OPve7-g";
    JwtService service =
        new DefaultJwtService(
            "0123456789012345678901234567890123456789012345678901234567890123", 3600);
    Assertions.assertEquals(Optional.of("legacy-user-id"), service.getSubFromToken(token));
  }
}
