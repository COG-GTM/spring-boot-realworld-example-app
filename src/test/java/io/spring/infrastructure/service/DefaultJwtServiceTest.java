package io.spring.infrastructure.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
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
  public void should_sign_with_hs512_when_secret_is_at_least_64_bytes() {
    JwtService service = new DefaultJwtService(SECRET + "1231", 3600);
    String token = service.toToken(new User("email@email.com", "username", "123", "", ""));
    Assertions.assertTrue(service.getSubFromToken(token).isPresent());
    String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]));
    Assertions.assertTrue(header.contains("\"alg\":\"HS512\""), header);
  }

  // Tokens as issued by jjwt 0.11 (sub "legacy-user-id", exp 2100-01-01); 0.11 picked the HMAC
  // algorithm from the secret length, so cover each one.
  @Test
  public void should_parse_hs512_token_issued_before_jjwt_upgrade() {
    assertParsesLegacyToken(
        SECRET + "1231",
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0.pziqg4gVU3s2dF0f8EKPASx-ZZSR8fmoLZZgxj_N6m_jF4i8ynyLKg_U2kYtlCwXpZCG94xttuERn777lFacIw");
  }

  @Test
  public void should_parse_hs384_token_issued_before_jjwt_upgrade() {
    assertParsesLegacyToken(
        SECRET,
        "eyJhbGciOiJIUzM4NCJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0.nNEgt--7XfzXrbpXNcEuAIf19XA8qzXTPMrttnKg2FWDfNSHk2pS9f1En9z-MXxd");
  }

  @Test
  public void should_parse_hs256_token_issued_before_jjwt_upgrade() {
    assertParsesLegacyToken(
        SECRET.substring(0, 32),
        "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0.GxYGjz1eFuy_fpP66_YQVYZGDqTIZff_LwvM344QYkI");
  }

  private static void assertParsesLegacyToken(String secret, String token) {
    JwtService service = new DefaultJwtService(secret, 3600);
    Assertions.assertEquals(Optional.of("legacy-user-id"), service.getSubFromToken(token));
  }

  @Test
  public void should_get_null_with_wrong_jwt() {
    Optional<String> optional = jwtService.getSubFromToken("123");
    Assertions.assertFalse(optional.isPresent());
  }

  @Test
  public void should_get_null_with_expired_jwt() {
    String token =
        Jwts.builder()
            .subject("aisensiy")
            .expiration(new Date(System.currentTimeMillis() - 60_000))
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()))
            .compact();
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }
}
