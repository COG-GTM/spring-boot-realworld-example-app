package io.spring.api.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@Getter
@ResponseStatus(value = HttpStatus.NOT_FOUND)
public class ResourceNotFoundException extends RuntimeException {
  private final String resource;

  public ResourceNotFoundException() {
    this("resource");
  }

  public ResourceNotFoundException(String resource) {
    this.resource = resource;
  }
}
