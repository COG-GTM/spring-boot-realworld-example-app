package io.spring.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import io.spring.core.service.JwtService;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

public class RateLimitingFilterEvictionTest {
  private RateLimitingFilter filter;

  @BeforeEach
  public void setUp() {
    filter = new RateLimitingFilter();
    ReflectionTestUtils.setField(filter, "jwtService", mock(JwtService.class));
    ReflectionTestUtils.setField(filter, "authCapacity", 5L);
    ReflectionTestUtils.setField(filter, "defaultCapacity", 100L);
    ReflectionTestUtils.setField(filter, "period", Duration.ofMillis(300));
  }

  @Test
  public void should_reject_nonpositive_settings_at_startup() {
    ReflectionTestUtils.setField(filter, "period", Duration.ZERO);
    assertThrows(IllegalStateException.class, filter::afterPropertiesSet);

    ReflectionTestUtils.setField(filter, "period", null);
    assertThrows(IllegalStateException.class, filter::afterPropertiesSet);

    ReflectionTestUtils.setField(filter, "period", Duration.ofMinutes(1));
    ReflectionTestUtils.setField(filter, "authCapacity", 0L);
    assertThrows(IllegalStateException.class, filter::afterPropertiesSet);
  }

  @Test
  public void should_evict_only_fully_refilled_buckets() throws Exception {
    send("POST", "/users/login", "10.0.0.1");
    send("GET", "/tags", "10.0.0.2");
    assertEquals(2, filter.bucketCount());

    Thread.sleep(400);
    for (int i = 0; i < 5; i++) {
      send("POST", "/users/login", "10.0.0.3");
    }
    filter.evictIdleBuckets();

    assertEquals(1, filter.bucketCount());
  }

  private void send(String method, String path, String ip) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    request.setRemoteAddr(ip);
    filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
  }
}
