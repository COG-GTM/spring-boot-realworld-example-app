package io.spring.application.user;

import static org.mockito.Mockito.mock;

import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import javax.validation.Validation;
import javax.validation.Validator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

public class UserServiceTest {
  private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
  private final UserService userService =
      new UserService(mock(UserRepository.class), passwordEncoder);

  @Test
  public void should_hash_new_password_on_update() {
    User user = new User("a@b.com", "user", passwordEncoder.encode("oldpassword"), null, null);
    String newPassword = "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00abcd";

    userService.updateUser(
        new UpdateUserCommand(user, UpdateUserParam.builder().password(newPassword).build()));

    Assertions.assertTrue(passwordEncoder.matches(newPassword, user.getPassword()));
    Assertions.assertFalse(passwordEncoder.matches("oldpassword", user.getPassword()));
  }

  @Test
  public void should_count_password_length_in_code_points() {
    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    String eightCodePoints = "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00abcd";
    String fourEmoji = "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00";

    Assertions.assertTrue(
        validator.validate(UpdateUserParam.builder().password(eightCodePoints).build()).isEmpty());
    Assertions.assertFalse(
        validator.validate(UpdateUserParam.builder().password(fourEmoji).build()).isEmpty());
  }
}
