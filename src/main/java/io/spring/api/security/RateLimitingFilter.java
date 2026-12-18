package io.spring.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.spring.api.exception.ErrorResource;
import io.spring.api.exception.FieldErrorResource;
import io.spring.core.service.JwtService;
import io.spring.core.user.User;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * Per-client token-bucket rate limiting backed by Bucket4j.
 *
 * <p>Clients are identified by user id when the request carries a valid JWT, otherwise by remote
 * address. {@code POST /users} and {@code POST /users/login} get a strict bandwidth with their own
 * bucket per remote address (a token never moves these anonymous endpoints to another bucket);
 * every other request (including {@code /graphql}) shares one moderate bucket per client.
 *
 * <p>Buckets live in this JVM's memory: they reset on restart and are not shared between instances,
 * which is fine for this single-node SQLite app. A clustered deployment needs a distributed
 * Bucket4j backend (e.g. a Redis-backed {@code ProxyManager}) instead of the local map. Behind a
 * reverse proxy, enable {@code server.forward-headers-strategy} so {@link
 * HttpServletRequest#getRemoteAddr()} returns the client address rather than the proxy's, and have
 * the proxy overwrite client-supplied forwarding headers so callers cannot choose their address.
 */
@SuppressWarnings("SpringJavaAutowiringInspection")
public class RateLimitingFilter extends OncePerRequestFilter {
  public static final String REMAINING_HEADER = "X-Rate-Limit-Remaining";

  private static final Set<String> STRICT_ROUTES = Set.of("POST /users", "POST /users/login");
  private static final String DEFAULT_ROUTE = "*";
  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  @Autowired private JwtService jwtService;

  @Value("${rate-limit.auth.capacity:5}")
  private long authCapacity;

  @Value("${rate-limit.default.capacity:100}")
  private long defaultCapacity;

  @Value("${rate-limit.period:1m}")
  private Duration period;

  private static final int EVICTION_THRESHOLD = 10_000;

  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
  private final AtomicLong lastEvictionNanos = new AtomicLong(System.nanoTime());

  @Override
  protected void initFilterBean() {
    if (authCapacity <= 0
        || defaultCapacity <= 0
        || period == null
        || period.isNegative()
        || period.isZero()) {
      throw new IllegalStateException(
          "rate-limit.auth.capacity, rate-limit.default.capacity and rate-limit.period must be positive");
    }
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String route = request.getMethod() + " " + pathWithinApplication(request);
    boolean strict = STRICT_ROUTES.contains(route);
    String clientKey = strict ? ipKey(request) : resolveClientKey(request);
    String bucketKey = (strict ? route : DEFAULT_ROUTE) + "|" + clientKey;

    ConsumptionProbe probe = consume(bucketKey, strict ? authCapacity : defaultCapacity);

    if (probe.isConsumed()) {
      response.setHeader(REMAINING_HEADER, String.valueOf(probe.getRemainingTokens()));
      filterChain.doFilter(request, response);
    } else {
      rejectRequest(response, probe);
    }
  }

  String resolveClientKey(HttpServletRequest request) {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof User) {
      return "user:" + ((User) authentication.getPrincipal()).getId();
    }
    return tokenFrom(request.getHeader(HttpHeaders.AUTHORIZATION))
        .flatMap(jwtService::getSubFromToken)
        .map(userId -> "user:" + userId)
        .orElseGet(() -> ipKey(request));
  }

  private static String ipKey(HttpServletRequest request) {
    return "ip:" + request.getRemoteAddr();
  }

  private ConsumptionProbe consume(String bucketKey, long capacity) {
    long last = lastEvictionNanos.get();
    if (buckets.size() >= EVICTION_THRESHOLD
        && !buckets.containsKey(bucketKey)
        && System.nanoTime() - last >= period.toNanos()
        && lastEvictionNanos.compareAndSet(last, System.nanoTime())) {
      evictIdleBuckets();
    }
    // Consuming inside compute() keeps it atomic with eviction, so a charged bucket is never
    // dropped.
    ConsumptionProbe[] probe = new ConsumptionProbe[1];
    buckets.compute(
        bucketKey,
        (k, existing) -> {
          Bucket bucket = existing != null ? existing : newBucket(capacity);
          probe[0] = bucket.tryConsumeAndReturnRemaining(1);
          return bucket;
        });
    return probe[0];
  }

  /** Drops fully refilled buckets; they behave exactly like a newly created bucket. */
  void evictIdleBuckets() {
    for (String key : buckets.keySet()) {
      buckets.computeIfPresent(
          key, (k, bucket) -> bucket.getAvailableTokens() >= capacityFor(k) ? null : bucket);
    }
  }

  private long capacityFor(String bucketKey) {
    return bucketKey.startsWith(DEFAULT_ROUTE + "|") ? defaultCapacity : authCapacity;
  }

  int bucketCount() {
    return buckets.size();
  }

  private Bucket newBucket(long capacity) {
    return Bucket.builder()
        .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, period).build())
        .build();
  }

  private void rejectRequest(HttpServletResponse response, ConsumptionProbe probe)
      throws IOException {
    long retryAfterSeconds =
        Math.max(
            1,
            (long)
                Math.ceil(probe.getNanosToWaitForRefill() / (double) TimeUnit.SECONDS.toNanos(1)));
    ErrorResource error =
        new ErrorResource(
            Collections.singletonList(
                new FieldErrorResource(
                    "request",
                    "rate limit",
                    "TooManyRequests",
                    "exceeded, retry in " + retryAfterSeconds + " seconds")));

    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
    response.setHeader(REMAINING_HEADER, "0");
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    OBJECT_MAPPER.writeValue(response.getOutputStream(), error);
  }

  private static String pathWithinApplication(HttpServletRequest request) {
    String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
  }

  private static Optional<String> tokenFrom(String header) {
    if (header == null) {
      return Optional.empty();
    }
    String[] split = header.split(" ");
    return split.length < 2 ? Optional.empty() : Optional.ofNullable(split[1]);
  }
}
