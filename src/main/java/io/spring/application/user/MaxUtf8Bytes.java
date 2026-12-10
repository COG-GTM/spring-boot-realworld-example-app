package io.spring.application.user;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

@Constraint(validatedBy = MaxUtf8BytesValidator.class)
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxUtf8Bytes {
  int value() default 72;

  String message() default "exceeds maximum byte length";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
