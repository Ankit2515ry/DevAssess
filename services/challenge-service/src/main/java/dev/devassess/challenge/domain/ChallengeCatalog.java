package dev.devassess.challenge.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read access to published challenges. The domain only states what it needs; the persistence
 * package implements it (like an abstract base class in C++).
 */
public interface ChallengeCatalog {

    /**
     * Newest first.
     *
     * @param before only challenges older than this id; null starts at the newest
     */
    List<ChallengeSummary> findPublished(CatalogFilter filter, UUID before, int max);

    Optional<ChallengeDetails> findPublishedBySlug(String slug);

    /** Where the text of the ticket is stored. */
    Optional<String> findTicketKey(String slug, int version);

    Optional<String> findTicketKey(UUID versionId);

    Optional<LaunchSpec> findLaunchSpec(String slug, String stackProfile);

    /** A contest keeps the version that it was created with. */
    Optional<LaunchSpec> findLaunchSpec(UUID versionId, String stackProfile);

    Optional<CurrentVersion> findCurrentVersion(String slug);
}
