package io.spring.application.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Set;
import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorFactory;
import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

public class UserServiceTest {
  private UserRepository userRepository;
  private PasswordEncoder passwordEncoder;
  private UserService userService;
  private User user;

  @BeforeEach
  public void setUp() {
    userRepository = mock(UserRepository.class);
    passwordEncoder = new BCryptPasswordEncoder();
    userService = new UserService(userRepository, passwordEncoder);
    user = new User("john@jacob.com", "johnjacob", "123", "old bio", "old image");
  }

  @Test
  public void should_create_user_with_null_bio_and_image() {
    User created =
        userService.createUser(new RegisterParam("new@example.com", "newuser", "password"));

    assertNull(created.getBio());
    assertNull(created.getImage());
    assertTrue(passwordEncoder.matches("password", created.getPassword()));
    verify(userRepository).save(created);
  }

  @Test
  public void should_keep_bio_and_image_when_absent_from_request() {
    UpdateUserParam param = new UpdateUserParam();
    param.setUsername("renamed");

    userService.updateUser(new UpdateUserCommand(user, param));

    assertEquals("renamed", user.getUsername());
    assertEquals("old bio", user.getBio());
    assertEquals("old image", user.getImage());
    verify(userRepository).save(user);
  }

  @Test
  public void should_keep_bio_and_image_when_built_with_null_fields() {
    UpdateUserParam param =
        UpdateUserParam.builder()
            .email("new@example.com")
            .username(null)
            .password(null)
            .bio(null)
            .image(null)
            .build();

    userService.updateUser(new UpdateUserCommand(user, param));

    assertEquals("new@example.com", user.getEmail());
    assertEquals("old bio", user.getBio());
    assertEquals("old image", user.getImage());
  }

  @Test
  public void should_clear_bio_and_image_when_sent_empty_or_null() {
    UpdateUserParam param = new UpdateUserParam();
    param.setBio("");
    param.setImage(null);

    userService.updateUser(new UpdateUserCommand(user, param));

    assertNull(user.getBio());
    assertNull(user.getImage());
  }

  @Test
  public void should_set_bio_and_image_when_provided() {
    UpdateUserParam param = new UpdateUserParam();
    param.setBio("new bio");
    param.setImage("new image");

    userService.updateUser(new UpdateUserCommand(user, param));

    assertEquals("new bio", user.getBio());
    assertEquals("new image", user.getImage());
  }

  @Test
  public void should_track_presence_of_fields_set_via_setters() {
    UpdateUserParam param = new UpdateUserParam();
    param.setEmail("a@b.com");
    param.setPassword("secret12");

    assertTrue(param.isEmailPresent());
    assertTrue(param.isPasswordPresent());
    assertEquals(false, param.isUsernamePresent());
    assertEquals(false, param.isBioPresent());
    assertEquals(false, param.isImagePresent());
  }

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
  public void should_cascade_password_validation_from_update_user_command() {
    ConstraintValidatorFactory defaults =
        Validation.byDefaultProvider().configure().getDefaultConstraintValidatorFactory();
    Validator validator =
        Validation.byDefaultProvider()
            .configure()
            .constraintValidatorFactory(
                new ConstraintValidatorFactory() {
                  @Override
                  public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                    if (key != UpdateUserValidator.class) {
                      return defaults.getInstance(key);
                    }
                    UpdateUserValidator validator = new UpdateUserValidator();
                    ReflectionTestUtils.setField(validator, "userRepository", userRepository);
                    return key.cast(validator);
                  }

                  @Override
                  public void releaseInstance(ConstraintValidator<?, ?> instance) {}
                })
            .buildValidatorFactory()
            .getValidator();
    UpdateUserParam param = UpdateUserParam.builder().password("1234567").build();

    Set<ConstraintViolation<UpdateUserCommand>> violations =
        validator.validate(new UpdateUserCommand(user, param));

    assertEquals(1, violations.size());
    ConstraintViolation<UpdateUserCommand> violation = violations.iterator().next();
    assertEquals("param.password", violation.getPropertyPath().toString());
    assertEquals("is too short (minimum is 8 characters)", violation.getMessage());
  }
}
