package io.spring.core.comment;

import lombok.Value;

@Value
public class CommentCreatedEvent {
  String commentId;
  String articleId;
  String actorId;
}
