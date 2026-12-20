package io.spring.application.user;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

class PasswordLengthValidator implements ConstraintValidator<PasswordLengthConstraint, String> {

  // BCrypt rejects inputs longer than 72 bytes.
  private static final int MAX_BYTES = 72;

  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    return value == null || value.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
  }
}
