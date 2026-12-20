package dev.devassess.platform.test;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Plays identity-service in tests: it signs tokens with its own key and serves the public key, so
 * the service under test checks tokens exactly as in production.
 */
public final class TestIdentityProvider {

    private static final RSAKey KEY = newKey();
    private static final HttpServer SERVER = start();

    private TestIdentityProvider() {
    }

    public static String issuer() {
        return "http://localhost:" + SERVER.getAddress().getPort();
    }

    /** Makes the service under test trust this provider. */
    public static void register(DynamicPropertyRegistry registry) {
        String prefix = "spring.security.oauth2.resourceserver.jwt.";
        registry.add(prefix + "issuer-uri", TestIdentityProvider::issuer);
        registry.add(prefix + "jwk-set-uri", () -> issuer() + "/oauth2/jwks");
    }

    /** Adds another endpoint, for example /oauth2/token. */
    public static void handle(String path, HttpHandler handler) {
        try {
            SERVER.removeContext(path);   // another test class may have used the same path
        } catch (IllegalArgumentException e) {
            // it was free
        }
        SERVER.createContext(path, handler);
    }

    public static String token(UUID user, String... roles) {
        return token(user, claims -> claims.claim("roles", List.of(roles)));
    }

    /** A valid token for our API, with changes. */
    public static String token(UUID user, Consumer<JWTClaimsSet.Builder> changes) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer()).subject(user.toString()).audience("devassess-api")
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600)));
        changes.accept(claims);
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims.build());
            jwt.sign(new RSASSASigner(KEY));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            byte[] keys = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/oauth2/jwks", exchange -> {
                try (exchange) {
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, keys.length);
                    exchange.getResponseBody().write(keys);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
