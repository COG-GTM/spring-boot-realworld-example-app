package io.spring.application.user;

import io.spring.core.user.User;
import javax.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
@UpdateUserConstraint
public class UpdateUserCommand {

  private User targetUser;
  @Valid private UpdateUserParam param;
}
