package io.spring.application.user;

import com.fasterxml.jackson.annotation.JsonRootName;
import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@JsonRootName("user")
@AllArgsConstructor
@NoArgsConstructor
public class RegisterParam {
  @NotBlank(message = "can't be blank")
  @Email(message = "is invalid")
  @DuplicatedEmailConstraint
  private String email;

  @NotBlank(message = "can't be blank")
  @DuplicatedUsernameConstraint
  private String username;

  @NotBlank(message = "can't be blank")
  @Pattern(regexp = "^$|[\\s\\S]{8,}", message = "is too short (minimum is 8 characters)")
  private String password;
}
