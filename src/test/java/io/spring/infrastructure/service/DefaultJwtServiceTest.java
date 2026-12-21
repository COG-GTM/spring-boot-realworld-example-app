package io.spring.infrastructure.service;

import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.util.Base64;
import java.util.Optional;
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
  public void should_get_null_with_tampered_payload() {
    String token = jwtService.toToken(new User("email@email.com", "username", "123", "", ""));
    String[] parts = token.split("\\.");
    String forgedPayload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("{\"sub\":\"attacker\",\"exp\":4102444800}".getBytes());
    String tampered = parts[0] + "." + forgedPayload + "." + parts[2];
    Assertions.assertFalse(jwtService.getSubFromToken(tampered).isPresent());
  }

  @Test
  public void should_get_null_with_unsigned_token() {
    String header =
        Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
    String payload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("{\"sub\":\"attacker\",\"exp\":4102444800}".getBytes());
    Assertions.assertFalse(jwtService.getSubFromToken(header + "." + payload + ".").isPresent());
  }

  @Test
  public void should_sign_with_hs512_and_reject_other_key_for_64_byte_secret() {
    String secret = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    JwtService hs512Service = new DefaultJwtService(secret, 3600);
    JwtService otherHs512Service = new DefaultJwtService(secret.replace('0', 'z'), 3600);
    User user = new User("email@email.com", "username", "123", "", "");

    String token = hs512Service.toToken(user);
    String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]));

    Assertions.assertTrue(header.contains("\"alg\":\"HS512\""));
    Assertions.assertEquals(Optional.of(user.getId()), hs512Service.getSubFromToken(token));
    Assertions.assertFalse(otherHs512Service.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_accept_unexpired_token_issued_by_jjwt_0_11_2() {
    JwtService hs512Service =
        new DefaultJwtService(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 3600);
    // Minted with jjwt 0.11.2 (pre-upgrade) using the secret above; expires 2100-01-01.
    String token =
        "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJwcmUtdXBncmFkZS11c2VyIiwiZXhwIjo0MTAyNDQ0ODAwfQ.sQh3A_o_NdRkRNO_J0Ozk4bqXdDc48831EXuYHRZ-Hro93XDUfztTtn-b6zWX3O1s3tQx9iuE1hGVx5ZxAAmKQ";

    Assertions.assertEquals(Optional.of("pre-upgrade-user"), hs512Service.getSubFromToken(token));
  }
}
