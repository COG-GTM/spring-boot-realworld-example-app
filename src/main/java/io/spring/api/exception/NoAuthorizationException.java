package io.spring.api.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@Getter
@ResponseStatus(HttpStatus.FORBIDDEN)
public class NoAuthorizationException extends RuntimeException {
  private final String resource;

  public NoAuthorizationException() {
    this("resource");
  }

  public NoAuthorizationException(String resource) {
    this.resource = resource;
  }
}
