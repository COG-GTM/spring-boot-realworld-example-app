package io.spring.application.user;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PasswordLengthValidatorTest {

  private PasswordLengthValidator validator;

  @BeforeEach
  public void setUp() {
    validator = new PasswordLengthValidator();
  }

  @Test
  public void should_accept_null_password() {
    Assertions.assertTrue(validator.isValid(null, null));
  }

  @Test
  public void should_accept_password_of_exactly_72_ascii_bytes() {
    Assertions.assertTrue(validator.isValid("a".repeat(72), null));
  }

  @Test
  public void should_reject_password_of_73_ascii_bytes() {
    Assertions.assertFalse(validator.isValid("a".repeat(73), null));
  }

  @Test
  public void should_count_utf8_bytes_not_characters() {
    // "\u00e9" is 2 bytes in UTF-8.
    Assertions.assertTrue(validator.isValid("\u00e9".repeat(36), null));
    Assertions.assertFalse(validator.isValid("\u00e9".repeat(37), null));
  }

  @Test
  public void should_report_message_on_register_param_password() {
    try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
      Validator beanValidator = factory.getValidator();

      Set<ConstraintViolation<RegisterParam>> violations =
          beanValidator.validateProperty(
              new RegisterParam("a@b.com", "user", "a".repeat(73)), "password");

      Assertions.assertEquals(1, violations.size());
      Assertions.assertEquals(
          "is too long (maximum is 72 bytes)", violations.iterator().next().getMessage());
      Assertions.assertTrue(
          beanValidator
              .validateProperty(new RegisterParam("a@b.com", "user", "a".repeat(72)), "password")
              .isEmpty());
    }
  }
}
