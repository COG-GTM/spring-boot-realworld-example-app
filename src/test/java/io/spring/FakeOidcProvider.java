package io.spring;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** In-process OIDC provider serving discovery, JWKS and a configurable token endpoint. */
public class FakeOidcProvider implements AutoCloseable {
  private final HttpServer server;
  private final RSAKey signingKey;
  private final AtomicInteger discoveryRequests = new AtomicInteger();
  private final List<String> tokenRequestBodies = new CopyOnWriteArrayList<>();
  private final List<String> tokenRequestAuthorizations = new CopyOnWriteArrayList<>();
  private volatile int tokenStatus = 200;
  private volatile String tokenResponse = "{}";

  public FakeOidcProvider() throws IOException, JOSEException {
    signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/.well-known/openid-configuration",
        exchange -> {
          discoveryRequests.incrementAndGet();
          String issuer = issuer();
          respond(
              exchange,
              200,
              "{\"issuer\":\""
                  + issuer
                  + "\",\"authorization_endpoint\":\""
                  + issuer
                  + "/authorize\",\"token_endpoint\":\""
                  + issuer
                  + "/token\",\"jwks_uri\":\""
                  + issuer
                  + "/jwks\",\"response_types_supported\":[\"code\"],"
                  + "\"subject_types_supported\":[\"public\"],"
                  + "\"id_token_signing_alg_values_supported\":[\"RS256\"]}");
        });
    server.createContext(
        "/jwks",
        exchange -> respond(exchange, 200, new JWKSet(signingKey.toPublicJWK()).toString()));
    server.createContext(
        "/token",
        exchange -> {
          tokenRequestBodies.add(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          tokenRequestAuthorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
          respond(exchange, tokenStatus, tokenResponse);
        });
    server.start();
  }

  public String issuer() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  public void respondToTokenRequests(int status, String body) {
    tokenStatus = status;
    tokenResponse = body;
  }

  public int discoveryRequests() {
    return discoveryRequests.get();
  }

  public List<String> tokenRequestBodies() {
    return tokenRequestBodies;
  }

  public List<String> tokenRequestAuthorizations() {
    return tokenRequestAuthorizations;
  }

  public String sign(JWTClaimsSet claims) throws JOSEException {
    return sign(claims, signingKey);
  }

  public static String sign(JWTClaimsSet claims, RSAKey key) throws JOSEException {
    SignedJWT jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
    jwt.sign(new RSASSASigner(key));
    return jwt.serialize();
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
