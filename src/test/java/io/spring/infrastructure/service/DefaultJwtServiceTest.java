package io.spring.infrastructure.service;

import io.jsonwebtoken.security.WeakKeyException;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.Properties;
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
  public void should_accept_hs512_token_issued_by_jjwt_0_11() {
    // Signed by the previous jjwt 0.11.2 DefaultJwtService with the key below; expires in 2100.
    String token =
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJsZWdhY3ktdXNlci1pZCIsImV4cCI6NDEwMjQ0NDgwMH0.1bINbtlSnHotNmF0n_7wz5jhYnzx13-HM7EMuCoyro6FGC_1LHP0BibNm-b81XLS88V5DA0Soee5vd6OPve7-g";
    JwtService service =
        new DefaultJwtService(
            "0123456789012345678901234567890123456789012345678901234567890123", 3600);
    Assertions.assertEquals(Optional.of("legacy-user-id"), service.getSubFromToken(token));
  }

  @Test
  public void should_sign_with_hs512_for_configured_secret() throws IOException {
    Properties properties = new Properties();
    try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
      properties.load(in);
    }
    JwtService service = new DefaultJwtService(properties.getProperty("jwt.secret"), 3600);
    String token = service.toToken(new User("email@email.com", "username", "123", "", ""));
    String header =
        new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
    Assertions.assertTrue(header.contains("\"alg\":\"HS512\""), header);
  }

  @Test
  public void should_reject_token_signed_with_another_secret() {
    JwtService other =
        new DefaultJwtService("abcdefghijabcdefghijabcdefghijabcdefghijabcdefghijabcdefghij", 3600);
    String token = other.toToken(new User("email@email.com", "username", "123", "", ""));
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_reject_tampered_token() {
    String token = jwtService.toToken(new User("email@email.com", "username", "123", "", ""));
    String[] parts = token.split("\\.");
    String forgedPayload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                "{\"sub\":\"someone-else\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));
    Assertions.assertFalse(
        jwtService.getSubFromToken(parts[0] + "." + forgedPayload + "." + parts[2]).isPresent());
  }

  @Test
  public void should_reject_unsigned_token() {
    String header =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
    String payload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                "{\"sub\":\"123\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));
    Assertions.assertFalse(jwtService.getSubFromToken(header + "." + payload + ".").isPresent());
  }

  @Test
  public void should_fail_fast_for_secret_shorter_than_256_bits() {
    Assertions.assertThrows(
        WeakKeyException.class, () -> new DefaultJwtService("too-short-secret", 3600));
  }
}
