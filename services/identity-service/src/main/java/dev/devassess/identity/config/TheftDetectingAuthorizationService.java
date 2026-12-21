package dev.devassess.identity.config;

import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.UuidV7;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

/**
 * Detects reuse of an already-rotated refresh token and deletes the whole authorization row,
 * immediately revoking the active token chain as well (design 06 §3.2).
 *
 * Spring Authorization Server overwrites refresh_token_value on rotation, so we record the SHA-256
 * hash of each replaced token in oauth2_refresh_token_history (never the raw token).
 */
class TheftDetectingAuthorizationService implements OAuth2AuthorizationService {

    private static final Logger log = LoggerFactory.getLogger(TheftDetectingAuthorizationService.class);
    static final UUID ANONYMOUS_ACTOR = new UUID(0L, 0L);

    private record HistoryEntry(String authorizationId, String principalName) {
    }

    private final OAuth2AuthorizationService delegate;
    private final JdbcClient jdbc;
    private final AuditStore audit;

    TheftDetectingAuthorizationService(OAuth2AuthorizationService delegate, JdbcClient jdbc, AuditStore audit) {
        this.delegate = delegate;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Override
    public void save(OAuth2Authorization authorization) {
        if (authorization.getRefreshToken() != null) {
            String nextToken = authorization.getRefreshToken().getToken().getTokenValue();
            Optional<String> previous = jdbc.sql("""
                    SELECT refresh_token_value FROM oauth2_authorization WHERE id = :id
                    """).param("id", authorization.getId()).query(String.class).optional();
            if (previous.isPresent() && previous.get() != null && !previous.get().equals(nextToken)) {
                jdbc.sql("""
                        INSERT INTO oauth2_refresh_token_history (token_hash, authorization_id, principal_name)
                        VALUES (:hash, :authId, :principal) ON CONFLICT DO NOTHING
                        """)
                        .param("hash", sha256(previous.get()))
                        .param("authId", authorization.getId())
                        .param("principal", authorization.getPrincipalName())
                        .update();
            }
        }
        delegate.save(authorization);
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        jdbc.sql("DELETE FROM oauth2_refresh_token_history WHERE authorization_id = :id")
                .param("id", authorization.getId()).update();
        delegate.remove(authorization);
    }

    @Override
    public OAuth2Authorization findById(String id) {
        return delegate.findById(id);
    }

    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType tokenType) {
        OAuth2Authorization authorization = delegate.findByToken(token, tokenType);
        if (!OAuth2TokenType.REFRESH_TOKEN.equals(tokenType)) {
            return authorization;
        }
        if (authorization != null && authorization.getRefreshToken() != null
                && authorization.getRefreshToken().isInvalidated()) {
            revokeChain(authorization.getId(), authorization.getPrincipalName());
            return authorization;
        }
        if (authorization == null && token != null) {
            jdbc.sql("""
                    SELECT authorization_id, principal_name FROM oauth2_refresh_token_history
                    WHERE token_hash = :hash
                    """).param("hash", sha256(token))
                    .query((row, n) -> new HistoryEntry(row.getString("authorization_id"),
                            row.getString("principal_name")))
                    .optional()
                    .ifPresent(hit -> revokeChain(hit.authorizationId(), hit.principalName()));
        }
        return authorization;
    }

    private void revokeChain(String authorizationId, String principalName) {
        OAuth2Authorization active = delegate.findById(authorizationId);
        if (active != null) {
            delegate.remove(active);
        }
        int removedHistory = jdbc.sql("DELETE FROM oauth2_refresh_token_history WHERE authorization_id = :id")
                .param("id", authorizationId).update();
        if (active == null && removedHistory == 0) {
            return;   // already revoked by an earlier lookup in the same request
        }
        UUID actor = parseUserId(principalName);
        log.warn("Revoked authorization {} for user {} after refresh-token reuse", authorizationId, principalName);
        audit.add(UuidV7.create(), Instant.now(), "identity-service",
                new AuditRecordedV1(actor, "REFRESH_TOKEN_REUSED", "user/" + principalName,
                        null, Map.of("authorizationId", authorizationId)));
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static UUID parseUserId(String principalName) {
        try {
            return UUID.fromString(principalName);
        } catch (IllegalArgumentException e) {
            return ANONYMOUS_ACTOR;
        }
    }
}
