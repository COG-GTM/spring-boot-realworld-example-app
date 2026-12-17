package io.spring.application.user;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

public class MaxUtf8BytesValidator implements ConstraintValidator<MaxUtf8BytesConstraint, String> {

  private int maxBytes;

  @Override
  public void initialize(MaxUtf8BytesConstraint constraintAnnotation) {
    this.maxBytes = constraintAnnotation.value();
  }

  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    if (value == null) {
      return true;
    }
    return value.getBytes(StandardCharsets.UTF_8).length <= maxBytes;
  }
}
