package io.spring.infrastructure.service;

import io.jsonwebtoken.security.WeakKeyException;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DefaultJwtServiceTest {

  private static final String SECRET =
      "123123123123123123123123123123123123123123123123123123123123";

  private JwtService jwtService;
  private User user;

  @BeforeEach
  public void setUp() {
    jwtService = new DefaultJwtService(SECRET, 3600);
    user = new User("email@email.com", "username", "123", "", "");
  }

  @Test
  public void should_generate_and_parse_token() {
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
  public void should_get_null_with_expired_jwt_signed_by_same_key() {
    JwtService expiringService = new DefaultJwtService(SECRET, -60);
    String token = expiringService.toToken(user);
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_sign_with_hs512_for_64_byte_secret() {
    JwtService hs512Service =
        new DefaultJwtService(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 3600);
    String token = hs512Service.toToken(user);
    Assertions.assertEquals(Optional.of(user.getId()), hs512Service.getSubFromToken(token));
    String header = token.split("\\.")[0];
    String decoded = new String(Base64.getUrlDecoder().decode(header), StandardCharsets.UTF_8);
    Assertions.assertTrue(decoded.contains("\"HS512\""), decoded);
  }

  @Test
  public void should_accept_hs512_token_issued_before_jjwt_upgrade() {
    JwtService service =
        new DefaultJwtService(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdeflegacy-session-secret",
            3600);
    String legacyToken =
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0."
            + "s1P2xJ4lqoRC9tPaGp9tXMQZpQhlAmOZzOEkGOmzSDT5phvl3jTAYC6qSYq6hw56iWmTxL0P-2FjN1N75J1cZQ";
    Assertions.assertEquals(Optional.of("legacy-user-id"), service.getSubFromToken(legacyToken));
  }

  @Test
  public void should_get_null_with_jwt_signed_by_other_secret() {
    JwtService otherService =
        new DefaultJwtService("456456456456456456456456456456456456456456456456456456456456", 3600);
    String token = otherService.toToken(user);
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_tampered_payload() {
    String[] parts = jwtService.toToken(user).split("\\.");
    String forgedPayload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                "{\"sub\":\"attacker\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));
    String token = parts[0] + "." + forgedPayload + "." + parts[2];
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_get_null_with_unsigned_jwt() {
    Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
    String header = encoder.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
    String payload =
        encoder.encodeToString(
            ("{\"sub\":\"" + user.getId() + "\",\"exp\":4102444800}")
                .getBytes(StandardCharsets.UTF_8));
    Assertions.assertFalse(jwtService.getSubFromToken(header + "." + payload + ".").isPresent());
  }

  @Test
  public void should_reject_secret_shorter_than_256_bits() {
    Assertions.assertThrows(
        WeakKeyException.class, () -> new DefaultJwtService("too-short-secret", 3600));
  }
}
