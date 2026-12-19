package dev.devassess.challenge.infra.persistence;

import java.util.Collection;
import java.util.List;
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
}
