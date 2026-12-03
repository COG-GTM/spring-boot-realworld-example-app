package io.spring.api;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.UrlHandlerFilter;

// Spring 6 no longer matches "/articles/" to "/articles"; strip the slash after security runs.
@Configuration
public class TrailingSlashConfig {

  @Bean
  public UrlHandlerFilter trailingSlashFilter() {
    return UrlHandlerFilter.trailingSlashHandler("/**").wrapRequest().build();
  }
}
