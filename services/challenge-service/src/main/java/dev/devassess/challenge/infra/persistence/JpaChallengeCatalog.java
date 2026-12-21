package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.CatalogFilter;
import dev.devassess.challenge.domain.ChallengeCatalog;
import dev.devassess.challenge.domain.ChallengeDetails;
import dev.devassess.challenge.domain.ChallengeSummary;
import dev.devassess.challenge.domain.CurrentVersion;
import dev.devassess.challenge.domain.LaunchSpec;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
class JpaChallengeCatalog implements ChallengeCatalog {

    private final EntityManager entityManager;
    private final ChallengeVersionRepository versions;
    private final ChallengeStackRepository stacks;

    JpaChallengeCatalog(EntityManager entityManager, ChallengeVersionRepository versions,
            ChallengeStackRepository stacks) {
        this.entityManager = entityManager;
        this.versions = versions;
        this.stacks = stacks;
    }

    @Override
    public List<ChallengeSummary> findPublished(CatalogFilter filter, UUID before, int max) {
        // Only fixed text is added to the query. Values from the caller are always parameters,
        // so SQL injection is not possible.
        StringBuilder query = new StringBuilder("""
                select v from ChallengeVersionEntity v join fetch v.challenge c
                where v.version = c.currentVersion
                  and c.status = ChallengeStatus.PUBLISHED and v.status = VersionStatus.PUBLISHED
                """);
        Map<String, Object> parameters = new HashMap<>();
        if (before != null) {
            query.append(" and c.id < :before");
            parameters.put("before", before);
        }
        if (filter.difficulty() != null) {
            query.append(" and c.difficulty = :difficulty");
            parameters.put("difficulty", filter.difficulty());
        }
        if (filter.tag() != null) {
            // PostgreSQL's "contains" operator, which can use the index on tags. The cast is needed
            // because Hibernate would send varchar, and PostgreSQL does not mix it with text[].
            query.append(" and cast(sql('(? @> array[cast(? as text)])', c.tags, :tag) as Boolean) = true");
            parameters.put("tag", filter.tag());
        }
        if (filter.stackFamily() != null) {
            query.append("""
                     and exists (select 1 from ChallengeStackEntity s
                                 where s.version = v and s.stackProfile.family = :stack)
                    """);
            parameters.put("stack", filter.stackFamily());
        }
        query.append(" order by c.id desc");

        TypedQuery<ChallengeVersionEntity> typed =
                entityManager.createQuery(query.toString(), ChallengeVersionEntity.class);
        parameters.forEach(typed::setParameter);
        List<ChallengeVersionEntity> found = typed.setMaxResults(max).getResultList();

        Map<UUID, List<String>> families = stacks
                .findByVersionIds(found.stream().map(ChallengeVersionEntity::id).toList()).stream()
                .collect(Collectors.groupingBy(ChallengeStackEntity::versionId,
                        Collectors.mapping(s -> s.stackProfile().family(), Collectors.toList())));
        return found.stream().map(v -> {
            ChallengeEntity c = v.challenge();
            return new ChallengeSummary(c.id(), c.slug(), c.title(), c.difficulty(), c.tags(),
                    families.getOrDefault(v.id(), List.of()), v.timeLimitMinutes());
        }).toList();
    }

    @Override
    public Optional<ChallengeDetails> findPublishedBySlug(String slug) {
        return versions.findCurrentBySlug(slug).map(v -> {
            ChallengeEntity c = v.challenge();
            List<ChallengeDetails.Stack> offered = stacks.findByVersionIds(List.of(v.id())).stream()
                    .map(s -> new ChallengeDetails.Stack(s.stackProfile().id(), s.stackProfile().family(),
                            s.editable(), s.deny()))
                    .toList();
            return new ChallengeDetails(c.slug(), c.title(), c.difficulty(), c.tags(), v.version(),
                    v.timeLimitMinutes(), v.aiPolicy(), offered);
        });
    }

    @Override
    public Optional<String> findTicketKey(String slug, int version) {
        return versions.findTicketKey(slug, version);
    }

    @Override
    public Optional<String> findTicketKey(UUID versionId) {
        return versions.findTicketKey(versionId);
    }

    @Override
    public Optional<LaunchSpec> findLaunchSpec(String slug, String stackProfile) {
        return stacks.findLaunchSpec(slug, stackProfile);
    }

    @Override
    public Optional<LaunchSpec> findLaunchSpec(UUID versionId, String stackProfile) {
        return stacks.findLaunchSpec(versionId, stackProfile);
    }

    @Override
    public Optional<CurrentVersion> findCurrentVersion(String slug) {
        return versions.findCurrentBySlug(slug).map(v -> new CurrentVersion(v.id(), v.challenge().slug(),
                v.challenge().title(), v.timeLimitMinutes(), stacks.findByVersionIds(List.of(v.id())).stream()
                        .map(s -> s.stackProfile().id()).toList()));
    }
}
