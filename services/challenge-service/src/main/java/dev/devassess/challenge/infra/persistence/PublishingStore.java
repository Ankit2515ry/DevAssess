package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.NewVersion;
import dev.devassess.grading.model.Manifest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The writing side of the catalog. Plain SQL fits better than entities here: nearly every
 * statement is one insert or one guarded update, and PostgreSQL compares the JSON for us.
 */
@Repository
public class PublishingStore {

    /** There is no user behind the command line yet. */
    private static final UUID SYSTEM = new UUID(0, 0);

    public record Version(UUID id, int version, String status) {
    }

    /** Texts with JSON stay texts here; the service reads them. */
    public record GradingRow(String slug, String manifest, String imageDigest, String starterKey,
            String starterSha256, int revision, String hiddenTestsKey, String hiddenTestsSha256,
            String expectedTests, String scoring) {
    }

    private final JdbcClient jdbc;

    PublishingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void saveStackProfile(String id, String family, String imageDigest, int reservationMb, int limitMb,
            String visibleTestCommand) {
        jdbc.sql("""
                INSERT INTO stack_profiles (id, family, image_digest, reservation_mb, limit_mb, visible_test_command,
                                            status)
                VALUES (:id, :family, :digest, :reservation, :limit, :command, 'ACTIVE')
                ON CONFLICT (id) DO UPDATE SET image_digest = excluded.image_digest,
                    reservation_mb = excluded.reservation_mb, limit_mb = excluded.limit_mb,
                    visible_test_command = excluded.visible_test_command
                """).param("id", id).param("family", family).param("digest", imageDigest)
                .param("reservation", reservationMb).param("limit", limitMb).param("command", visibleTestCommand)
                .update();
    }

    public boolean stackProfileExists(String id) {
        return jdbc.sql("SELECT count(*) FROM stack_profiles WHERE id = :id").param("id", id)
                .query(Integer.class).single() == 1;
    }

    /** Creates the challenge if it is new, and locks its row until the transaction ends. */
    public UUID lockChallenge(Manifest manifest) {
        jdbc.sql("""
                INSERT INTO challenges (slug, title, difficulty, tags, created_by)
                VALUES (:slug, :title, :difficulty, :tags, :user) ON CONFLICT (slug) DO NOTHING
                """).param("slug", manifest.slug()).param("title", manifest.title())
                .param("difficulty", manifest.difficulty()).param("tags", manifest.tags().toArray(String[]::new))
                .param("user", SYSTEM).update();
        return jdbc.sql("SELECT id FROM challenges WHERE slug = :slug FOR UPDATE").param("slug", manifest.slug())
                .query(UUID.class).single();
    }

    public Optional<Version> findByContent(UUID challengeId, String contentHash) {
        return jdbc.sql("""
                SELECT id, version, status FROM challenge_versions
                WHERE challenge_id = :challenge AND content_hash = :hash
                """).param("challenge", challengeId).param("hash", contentHash).query(Version.class).optional();
    }

    public Version insertVersion(UUID challengeId, Manifest manifest, NewVersion version) {
        Version saved = jdbc.sql("""
                INSERT INTO challenge_versions (challenge_id, version, status, manifest, ticket_key,
                                                time_limit_minutes, ai_policy, source_commit, content_hash)
                SELECT :challenge, coalesce(max(version), 0) + 1, 'VALIDATED', :manifest::jsonb, :ticket, :minutes,
                       :aiPolicy, :commit, :hash
                FROM challenge_versions WHERE challenge_id = :challenge
                RETURNING id, version, status
                """).param("challenge", challengeId).param("manifest", version.manifest().toString())
                .param("ticket", version.ticketKey()).param("minutes", manifest.timeLimitMinutes())
                .param("aiPolicy", manifest.aiPolicy()).param("commit", version.sourceCommit())
                .param("hash", version.contentHash()).query(Version.class).single();
        for (NewVersion.Stack stack : version.stacks()) {
            jdbc.sql("""
                    INSERT INTO challenge_stacks (version_id, stack_profile, starter_key, starter_sha256,
                                                  grading_mode, editable, deny)
                    VALUES (:version, :stack, :key, :sha, :mode, :editable, :deny)
                    """).param("version", saved.id()).param("stack", stack.stackProfile())
                    .param("key", stack.starterKey()).param("sha", stack.starterSha256())
                    .param("mode", stack.gradingMode().name())
                    .param("editable", stack.editable().toArray(String[]::new))
                    .param("deny", stack.deny().toArray(String[]::new)).update();
        }
        return saved;
    }

    /** @return the number of the newest revision, if it is the same as this one */
    public Optional<Integer> findSameRevision(UUID versionId, String hiddenSha256, String expected, String scoring) {
        return jdbc.sql("""
                SELECT revision FROM grader_revisions g
                WHERE version_id = :version AND hidden_tests_sha256 = :sha AND expected_tests = :expected::jsonb
                  AND scoring = :scoring::jsonb
                  AND revision = (SELECT max(revision) FROM grader_revisions WHERE version_id = g.version_id)
                """).param("version", versionId).param("sha", hiddenSha256).param("expected", expected)
                .param("scoring", scoring).query(Integer.class).optional();
    }

    public int insertRevision(UUID versionId, NewVersion.Grader grader, String expected, String scoring) {
        return jdbc.sql("""
                INSERT INTO grader_revisions (version_id, revision, hidden_tests_key, hidden_tests_sha256,
                        expected_tests, scoring, validation_report_key, reason, created_by)
                SELECT :version, coalesce(max(revision), 0) + 1, :key, :sha, :expected::jsonb, :scoring::jsonb,
                       :report, :reason, :user
                FROM grader_revisions WHERE version_id = :version
                RETURNING revision
                """).param("version", versionId).param("key", grader.hiddenTestsKey())
                .param("sha", grader.hiddenTestsSha256()).param("expected", expected).param("scoring", scoring)
                .param("report", grader.validationReportKey()).param("reason", grader.reason())
                .param("user", SYSTEM).query(Integer.class).single();
    }

    /** @return false if there is no such version, or if it is retired */
    public boolean publish(UUID versionId) {
        int changed = jdbc.sql("""
                UPDATE challenge_versions SET status = 'PUBLISHED', published_at = coalesce(published_at, now())
                WHERE id = :id AND status IN ('VALIDATED','PUBLISHED') AND content_hash IS NOT NULL
                """).param("id", versionId).update();
        if (changed == 0) {
            return false;
        }
        jdbc.sql("""
                UPDATE challenges c SET status = 'PUBLISHED', current_version = v.version,
                    title = v.manifest ->> 'title', difficulty = v.manifest ->> 'difficulty',
                    tags = ARRAY(SELECT jsonb_array_elements_text(coalesce(v.manifest -> 'tags', '[]')))
                FROM challenge_versions v
                WHERE v.id = :id AND c.id = v.challenge_id
                """).param("id", versionId).update();
        return true;
    }

    public Optional<GradingRow> findGrading(UUID versionId, String stackProfile) {
        return jdbc.sql("""
                SELECT c.slug, v.manifest::text AS manifest, p.image_digest, s.starter_key, s.starter_sha256,
                       g.revision, g.hidden_tests_key, g.hidden_tests_sha256,
                       (g.expected_tests -> :stack)::text AS expected_tests, g.scoring::text AS scoring
                FROM challenge_versions v
                JOIN challenges c ON c.id = v.challenge_id
                JOIN challenge_stacks s ON s.version_id = v.id AND s.stack_profile = :stack
                JOIN stack_profiles p ON p.id = s.stack_profile
                JOIN grader_revisions g ON g.version_id = v.id
                WHERE v.id = :version ORDER BY g.revision DESC LIMIT 1
                """).param("version", versionId).param("stack", stackProfile).query(GradingRow.class).optional();
    }

    public Optional<String> findImage(String stackProfile) {
        return jdbc.sql("SELECT image_digest FROM stack_profiles WHERE id = :id").param("id", stackProfile)
                .query(String.class).optional();
    }

    public List<String> missingProfiles(List<String> profiles) {
        return profiles.stream().filter(p -> !stackProfileExists(p)).toList();
    }
}
