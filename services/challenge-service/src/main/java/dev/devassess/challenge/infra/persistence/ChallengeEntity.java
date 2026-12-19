package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.ChallengeStatus;
import dev.devassess.challenge.domain.Difficulty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "challenges")
class ChallengeEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)   // starts with the time, so newer ids are larger
    private UUID id;
    private String slug;
    private String title;
    @Enumerated(EnumType.STRING)
    private Difficulty difficulty;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private List<String> tags;
    @Enumerated(EnumType.STRING)
    private ChallengeStatus status;
    private Integer currentVersion;
    private UUID createdBy;
    @CreationTimestamp
    private Instant createdAt;

    protected ChallengeEntity() {
    }

    ChallengeEntity(String slug, String title, Difficulty difficulty, List<String> tags, ChallengeStatus status,
            Integer currentVersion, UUID createdBy) {
        this.slug = slug;
        this.title = title;
        this.difficulty = difficulty;
        this.tags = tags;
        this.status = status;
        this.currentVersion = currentVersion;
        this.createdBy = createdBy;
    }

    UUID id() {
        return id;
    }

    String slug() {
        return slug;
    }

    String title() {
        return title;
    }

    Difficulty difficulty() {
        return difficulty;
    }

    List<String> tags() {
        return List.copyOf(tags);
    }
}
