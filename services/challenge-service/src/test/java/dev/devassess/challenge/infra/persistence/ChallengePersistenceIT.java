package dev.devassess.challenge.infra.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.challenge.domain.AiPolicy;
import dev.devassess.challenge.domain.ChallengeDetails;
import dev.devassess.challenge.domain.ChallengeStatus;
import dev.devassess.challenge.domain.Difficulty;
import dev.devassess.challenge.domain.GradingMode;
import dev.devassess.challenge.domain.VersionStatus;
import dev.devassess.platform.test.ServiceIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entities and migrations against a real PostgreSQL. Each test is rolled back at the end.
 * CatalogApiIT uses the same database, so both need the same Flyway folders.
 */
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Transactional
class ChallengePersistenceIT extends ServiceIntegrationTest {

    @Autowired
    private StackProfileRepository profiles;
    @Autowired
    private ChallengeRepository challenges;
    @Autowired
    private ChallengeVersionRepository versions;
    @Autowired
    private ChallengeStackRepository stacks;
    @Autowired
    private JpaChallengeCatalog catalog;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void savesAndReadsACompleteChallenge() {
        StackProfileEntity java = profiles.save(
                new StackProfileEntity("java-spring-maven@9", "java-spring-maven", "digest", 2560, 3072, "mvn test"));
        ChallengeEntity challenge = challenges.save(newChallenge("complete"));
        ChallengeVersionEntity version = versions.save(new ChallengeVersionEntity(challenge, 1,
                VersionStatus.PUBLISHED, "{\"title\": \"x\"}", "ticket.md", 60, AiPolicy.HINTS, "a".repeat(40),
                Instant.now()));
        stacks.save(new ChallengeStackEntity(version, java, "starter", "b".repeat(64), "manifest",
                GradingMode.BLACK_BOX, List.of("src/**"), List.of("pom.xml")));
        stacks.flush();

        assertThat(challenge.id().version()).isEqualTo(7);
        assertThat(catalog.findPublishedBySlug("complete")).contains(new ChallengeDetails("complete", "A title",
                Difficulty.EASY, List.of("rest"), 1, 60, AiPolicy.HINTS,
                List.of(new ChallengeDetails.Stack("java-spring-maven@9", "java-spring-maven",
                        List.of("src/**"), List.of("pom.xml")))));
        // jsonb, not quoted text: PostgreSQL can look inside
        assertThat(jdbc.sql("select manifest ->> 'title' from challenge_versions where id = ?")
                .param(version.id()).query(String.class).single()).isEqualTo("x");
    }

    @Test
    void slugIsUnique() {
        challenges.saveAndFlush(newChallenge("same"));

        assertThatThrownBy(() -> challenges.saveAndFlush(newChallenge("same")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static ChallengeEntity newChallenge(String slug) {
        return new ChallengeEntity(slug, "A title", Difficulty.EASY, List.of("rest"), ChallengeStatus.PUBLISHED, 1,
                UUID.randomUUID());
    }
}
