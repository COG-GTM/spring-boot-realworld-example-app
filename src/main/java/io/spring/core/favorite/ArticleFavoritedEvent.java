package io.spring.core.favorite;

import lombok.Value;

@Value
public class ArticleFavoritedEvent {
  String articleId;
  String actorId;
}
