package io.spring.application.user;

import com.fasterxml.jackson.annotation.JsonRootName;
import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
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
  private String password;
}
