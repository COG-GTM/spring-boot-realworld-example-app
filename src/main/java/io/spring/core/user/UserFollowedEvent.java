package io.spring.core.user;

import lombok.Value;

@Value
public class UserFollowedEvent {
  String followerId;
  String followedId;
}
