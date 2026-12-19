package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.AiPolicy;
import dev.devassess.challenge.domain.VersionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** Never changes after it is published. A correction becomes a new version. */
@Entity
@Table(name = "challenge_versions")
class ChallengeVersionEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "challenge_id")
    private ChallengeEntity challenge;
    private int version;
    @Enumerated(EnumType.STRING)
    private VersionStatus status;
    @JdbcTypeCode(SqlTypes.JSON)
    private String manifest;
    private String ticketKey;
    private int timeLimitMinutes;
    @Enumerated(EnumType.STRING)
    private AiPolicy aiPolicy;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 40)
    private String sourceCommit;
    private Instant publishedAt;

    protected ChallengeVersionEntity() {
    }

    ChallengeVersionEntity(ChallengeEntity challenge, int version, VersionStatus status, String manifest,
            String ticketKey, int timeLimitMinutes, AiPolicy aiPolicy, String sourceCommit, Instant publishedAt) {
        this.challenge = challenge;
        this.version = version;
        this.status = status;
        this.manifest = manifest;
        this.ticketKey = ticketKey;
        this.timeLimitMinutes = timeLimitMinutes;
        this.aiPolicy = aiPolicy;
        this.sourceCommit = sourceCommit;
        this.publishedAt = publishedAt;
    }

    UUID id() {
        return id;
    }

    ChallengeEntity challenge() {
        return challenge;
    }

    int version() {
        return version;
    }

    int timeLimitMinutes() {
        return timeLimitMinutes;
    }

    AiPolicy aiPolicy() {
        return aiPolicy;
    }
}
