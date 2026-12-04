package io.spring.api;

import io.spring.Util;
import io.spring.api.exception.InvalidRequestException;
import io.spring.application.UserQueryService;
import io.spring.application.data.UserData;
import io.spring.application.data.UserWithToken;
import io.spring.application.user.UpdateUserCommand;
import io.spring.application.user.UpdateUserParam;
import io.spring.application.user.UserService;
import io.spring.core.user.User;
import java.util.HashMap;
import java.util.Map;
import javax.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/user")
@AllArgsConstructor
public class CurrentUserApi {
  private static final int MIN_PASSWORD_LENGTH = 8;

  private UserQueryService userQueryService;
  private UserService userService;

  @GetMapping
  public ResponseEntity currentUser(
      @AuthenticationPrincipal User currentUser,
      @RequestHeader(value = "Authorization") String authorization) {
    UserData userData = userQueryService.findById(currentUser.getId()).get();
    return ResponseEntity.ok(
        userResponse(new UserWithToken(userData, authorization.split(" ")[1])));
  }

  @PutMapping
  public ResponseEntity updateProfile(
      @AuthenticationPrincipal User currentUser,
      @RequestHeader("Authorization") String token,
      @Valid @RequestBody UpdateUserParam updateUserParam) {
    BindingResult errors = new BeanPropertyBindingResult(updateUserParam, "user");
    if (updateUserParam.isEmailPresent() && Util.isEmpty(updateUserParam.getEmail())) {
      errors.rejectValue("email", "NotBlank", "can't be blank");
    }
    if (updateUserParam.isUsernamePresent() && Util.isEmpty(updateUserParam.getUsername())) {
      errors.rejectValue("username", "NotBlank", "can't be blank");
    }
    if (updateUserParam.isPasswordPresent() && Util.isEmpty(updateUserParam.getPassword())) {
      errors.rejectValue("password", "NotBlank", "can't be blank");
    } else if (updateUserParam.isPasswordPresent()
        && updateUserParam.getPassword().codePointCount(0, updateUserParam.getPassword().length())
            < MIN_PASSWORD_LENGTH) {
      errors.rejectValue(
          "password", "Size", "is too short (minimum is " + MIN_PASSWORD_LENGTH + " characters)");
    }
    if (errors.hasErrors()) {
      throw new InvalidRequestException(errors);
    }

    userService.updateUser(new UpdateUserCommand(currentUser, updateUserParam));
    UserData userData = userQueryService.findById(currentUser.getId()).get();
    return ResponseEntity.ok(userResponse(new UserWithToken(userData, token.split(" ")[1])));
  }

  private Map<String, Object> userResponse(UserWithToken userWithToken) {
    return new HashMap<String, Object>() {
      {
        put("user", userWithToken);
      }
    };
  }
}
