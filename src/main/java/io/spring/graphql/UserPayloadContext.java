package io.spring.graphql;

import io.spring.core.user.User;
import lombok.Value;

@Value
public class UserPayloadContext {
  User user;
  String token;
}
