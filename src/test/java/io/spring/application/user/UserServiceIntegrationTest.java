package io.spring.application.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

// Covers UserService registration/update rules and the validators behind RegisterParam and
// UpdateUserCommand (application/user), against the real Spring context and SQLite schema.
@SpringBootTest(
    properties = "spring.datasource.url=jdbc:sqlite:file:user-auth-it?mode=memory&cache=shared")
public class UserServiceIntegrationTest {
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;

  @Value("${image.default}")
  private String defaultImage;

  private User register(String prefix) {
    String username = prefix + UUID.randomUUID().toString().substring(0, 8);
    return userService.createUser(
        new RegisterParam(username + "@example.com", username, "secret-pass"));
  }

  private static Map<String, String> violationsByField(ConstraintViolationException e) {
    return e.getConstraintViolations().stream()
        .collect(
            Collectors.toMap(
                v -> {
                  String path = v.getPropertyPath().toString();
                  return path.substring(path.lastIndexOf('.') + 1);
                },
                ConstraintViolation::getMessage));
  }

  @Test
  public void create_user_persists_hashed_password_default_image_and_empty_bio() {
    User created = register("alice");
    String username = created.getUsername();

    User stored = userRepository.findByUsername(username).orElseThrow(AssertionError::new);
    assertEquals(created.getId(), stored.getId());
    assertEquals(username + "@example.com", stored.getEmail());
    assertEquals("", stored.getBio());
    assertEquals(defaultImage, stored.getImage());
    assertTrue(!"secret-pass".equals(stored.getPassword()), "password must not be stored raw");
    assertTrue(passwordEncoder.matches("secret-pass", stored.getPassword()));
  }

  @Test
  public void create_user_rejects_duplicated_email_and_username() {
    String username = register("bob").getUsername();

    ConstraintViolationException e =
        assertThrows(
            ConstraintViolationException.class,
            () ->
                userService.createUser(
                    new RegisterParam(username + "@example.com", username, "other-pass")));

    Map<String, String> errors = violationsByField(e);
    assertEquals("duplicated email", errors.get("email"));
    assertEquals("duplicated username", errors.get("username"));
  }

  @Test
  public void create_user_rejects_blank_fields_and_malformed_email() {
    ConstraintViolationException e =
        assertThrows(
            ConstraintViolationException.class,
            () -> userService.createUser(new RegisterParam("not-an-email", "", "")));

    Map<String, String> errors = violationsByField(e);
    assertEquals("should be an email", errors.get("email"));
    assertEquals("can't be empty", errors.get("username"));
    assertEquals("can't be empty", errors.get("password"));
  }

  @Test
  public void update_user_changes_only_non_empty_fields() {
    User user = register("carol");
    String username = user.getUsername();
    String newUsername = "carol-renamed-" + UUID.randomUUID().toString().substring(0, 8);

    userService.updateUser(
        new UpdateUserCommand(
            user,
            UpdateUserParam.builder()
                .username(newUsername)
                .bio("I like tests")
                .image("https://example.com/carol.png")
                .build()));

    User stored = userRepository.findById(user.getId()).orElseThrow(AssertionError::new);
    assertEquals(newUsername, stored.getUsername());
    assertEquals(username + "@example.com", stored.getEmail());
    assertEquals("I like tests", stored.getBio());
    assertEquals("https://example.com/carol.png", stored.getImage());
    assertTrue(passwordEncoder.matches("secret-pass", stored.getPassword()));
  }

  @Test
  public void update_user_allows_keeping_own_email_and_username() {
    User user = register("dave");
    String username = user.getUsername();

    userService.updateUser(
        new UpdateUserCommand(
            user,
            UpdateUserParam.builder()
                .email(username + "@example.com")
                .username(username)
                .bio("same identity")
                .build()));

    assertEquals(
        "same identity",
        userRepository.findById(user.getId()).orElseThrow(AssertionError::new).getBio());
  }

  @Test
  public void update_user_rejects_email_and_username_taken_by_another_user() {
    String taken = register("erin").getUsername();
    User user = register("frank");

    ConstraintViolationException e =
        assertThrows(
            ConstraintViolationException.class,
            () ->
                userService.updateUser(
                    new UpdateUserCommand(
                        user,
                        UpdateUserParam.builder()
                            .email(taken + "@example.com")
                            .username(taken)
                            .build())));

    Map<String, String> errors = violationsByField(e);
    assertEquals("email already exist", errors.get("email"));
    assertEquals("username already exist", errors.get("username"));
  }
}
