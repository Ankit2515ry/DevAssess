package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.LaunchSpec;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ChallengeStackRepository extends JpaRepository<ChallengeStackEntity, ChallengeStackEntity.Key> {

    /** The stacks of many versions in one query, instead of one query per version. */
    @Query("""
            select s from ChallengeStackEntity s join fetch s.stackProfile p
            where s.key.versionId in :versionIds
            order by p.id
            """)
    List<ChallengeStackEntity> findByVersionIds(Collection<UUID> versionIds);

    @Query("""
            select new dev.devassess.challenge.domain.LaunchSpec(v.id, v.timeLimitMinutes, v.aiPolicy, p.id,
                p.imageDigest, p.reservationMb, p.limitMb, s.starterKey, s.starterSha256,
                p.visibleTestCommand)
            from ChallengeStackEntity s join s.version v join v.challenge c join s.stackProfile p
            where c.slug = :slug and p.id = :stackProfile and v.version = c.currentVersion
              and c.status = ChallengeStatus.PUBLISHED and v.status = VersionStatus.PUBLISHED
              and p.status = StackProfileStatus.ACTIVE
            """)
    Optional<LaunchSpec> findLaunchSpec(String slug, String stackProfile);

    /** One fixed version, even if a newer one is published or the challenge left the catalog. */
    @Query("""
            select new dev.devassess.challenge.domain.LaunchSpec(v.id, v.timeLimitMinutes, v.aiPolicy, p.id,
                p.imageDigest, p.reservationMb, p.limitMb, s.starterKey, s.starterSha256,
                p.visibleTestCommand)
            from ChallengeStackEntity s join s.version v join s.stackProfile p
            where v.id = :versionId and p.id = :stackProfile and p.status = StackProfileStatus.ACTIVE
              and v.status in (VersionStatus.PUBLISHED, VersionStatus.RETIRED)
            """)
    Optional<LaunchSpec> findLaunchSpec(UUID versionId, String stackProfile);
}
