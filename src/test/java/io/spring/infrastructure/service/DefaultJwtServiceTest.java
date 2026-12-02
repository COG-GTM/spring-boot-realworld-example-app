package io.spring.infrastructure.service;

import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class DefaultJwtServiceTest {

  private static final String SECRET =
      "123123123123123123123123123123123123123123123123123123123123123123123123";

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
  public void should_sign_with_hs512() {
    String token = jwtService.toToken(new User("email@email.com", "username", "123", "", ""));
    String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]));
    Assertions.assertTrue(header.contains("\"alg\":\"HS512\""), header);
  }

  @Test
  public void should_get_null_with_wrong_jwt() {
    Optional<String> optional = jwtService.getSubFromToken("123");
    Assertions.assertFalse(optional.isPresent());
  }

  @Test
  public void should_get_null_with_expired_jwt() {
    JwtService expiredIssuer = new DefaultJwtService(SECRET, -60);
    String token = expiredIssuer.toToken(new User("email@email.com", "username", "123", "", ""));
    Assertions.assertFalse(jwtService.getSubFromToken(token).isPresent());
  }

  @Test
  public void should_keep_hs256_for_256_bit_secret() {
    JwtService service = new DefaultJwtService("0123456789abcdef0123456789abcdef", 3600);
    User user = new User("email@email.com", "username", "123", "", "");
    String token = service.toToken(user);
    String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]));
    Assertions.assertTrue(header.contains("\"alg\":\"HS256\""), header);
    Assertions.assertEquals(user.getId(), service.getSubFromToken(token).orElse(null));
  }
}
