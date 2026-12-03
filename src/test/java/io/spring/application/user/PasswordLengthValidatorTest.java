package io.spring.application.user;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class PasswordLengthValidatorTest {

  private final PasswordLengthValidator validator = new PasswordLengthValidator();

  @Test
  public void should_accept_null_password() {
    assertTrue(validator.isValid(null, null));
  }

  @Test
  public void should_accept_password_of_exactly_72_bytes() {
    assertTrue(validator.isValid("a".repeat(72), null));
  }

  @Test
  public void should_reject_password_of_73_bytes() {
    assertFalse(validator.isValid("a".repeat(73), null));
  }

  @Test
  public void should_count_utf8_bytes_not_characters() {
    assertTrue(validator.isValid("\u00e9".repeat(36), null));
    assertFalse(validator.isValid("\u00e9".repeat(37), null));
  }

  @Test
  public void should_count_four_byte_code_points() {
    String emoji = new String(Character.toChars(0x1F600));
    assertTrue(validator.isValid(emoji.repeat(18), null));
    assertFalse(validator.isValid(emoji.repeat(18) + "a", null));
  }
}
