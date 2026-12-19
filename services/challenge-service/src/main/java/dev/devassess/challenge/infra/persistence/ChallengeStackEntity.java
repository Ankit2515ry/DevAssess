package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.GradingMode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A version of a challenge offered in one stack. */
@Entity
@Table(name = "challenge_stacks")
class ChallengeStackEntity {

    /** The primary key has two columns. */
    @Embeddable
    record Key(@Column(name = "version_id") UUID versionId, @Column(name = "stack_profile") String stackProfileId) {
    }

    @EmbeddedId
    private Key key;
    @MapsId("versionId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "version_id")
    private ChallengeVersionEntity version;
    @MapsId("stackProfileId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stack_profile")
    private StackProfileEntity stackProfile;
    private String starterKey;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "starter_sha256", length = 64)
    private String starterSha256;
    private String starterManifestKey;
    @Enumerated(EnumType.STRING)
    private GradingMode gradingMode;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private List<String> editable;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]")
    private List<String> deny;

    protected ChallengeStackEntity() {
    }

    ChallengeStackEntity(ChallengeVersionEntity version, StackProfileEntity stackProfile, String starterKey,
            String starterSha256, String starterManifestKey, GradingMode gradingMode, List<String> editable,
            List<String> deny) {
        this.key = new Key(version.id(), stackProfile.id());
        this.version = version;
        this.stackProfile = stackProfile;
        this.starterKey = starterKey;
        this.starterSha256 = starterSha256;
        this.starterManifestKey = starterManifestKey;
        this.gradingMode = gradingMode;
        this.editable = editable;
        this.deny = deny;
    }

    UUID versionId() {
        return key.versionId();
    }

    List<String> editable() {
        return editable;
    }

    List<String> deny() {
        return deny;
    }

    StackProfileEntity stackProfile() {
        return stackProfile;
    }
}
