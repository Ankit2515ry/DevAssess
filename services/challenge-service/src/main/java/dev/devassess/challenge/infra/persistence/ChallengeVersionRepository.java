package dev.devassess.challenge.infra.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ChallengeVersionRepository extends JpaRepository<ChallengeVersionEntity, UUID> {

    /** The version that candidates see now. "join fetch" loads the challenge in the same query. */
    @Query("""
            select v from ChallengeVersionEntity v join fetch v.challenge c
            where c.slug = :slug and v.version = c.currentVersion
              and c.status = ChallengeStatus.PUBLISHED and v.status = VersionStatus.PUBLISHED
            """)
    Optional<ChallengeVersionEntity> findCurrentBySlug(String slug);

    @Query("""
            select v.ticketKey from ChallengeVersionEntity v join v.challenge c
            where c.slug = :slug and v.version = :version
              and c.status = ChallengeStatus.PUBLISHED and v.status = VersionStatus.PUBLISHED
            """)
    Optional<String> findTicketKey(String slug, int version);

    @Query("select v.ticketKey from ChallengeVersionEntity v where v.id = :id")
    Optional<String> findTicketKey(UUID id);
}
