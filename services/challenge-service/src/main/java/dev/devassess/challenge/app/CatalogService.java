package dev.devassess.challenge.app;

import dev.devassess.challenge.domain.CatalogFilter;
import dev.devassess.challenge.domain.ChallengeCatalog;
import dev.devassess.challenge.domain.ChallengeDetails;
import dev.devassess.challenge.domain.ChallengeSummary;
import dev.devassess.challenge.domain.CurrentVersion;
import dev.devassess.challenge.domain.LaunchSpec;
import dev.devassess.platform.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogService {

    /** @param next pass it as "after" to get the next page; null on the last page */
    public record Page(List<ChallengeSummary> items, UUID next) {
    }

    private final ChallengeCatalog catalog;

    CatalogService(ChallengeCatalog catalog) {
        this.catalog = catalog;
    }

    public Page list(CatalogFilter filter, UUID after, int limit) {
        // Ask for one more than needed: if it exists, there is another page.
        List<ChallengeSummary> found = catalog.findPublished(filter, after, limit + 1);
        if (found.size() <= limit) {
            return new Page(found, null);
        }
        List<ChallengeSummary> items = found.subList(0, limit);
        return new Page(items, items.getLast().id());
    }

    public String ticketKey(String slug, int version) {
        return catalog.findTicketKey(slug, version)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no published challenge with this slug and version."));
    }

    public String ticketKey(UUID versionId) {
        return catalog.findTicketKey(versionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no such version."));
    }

    public LaunchSpec launchSpec(String slug, String stackProfile) {
        return catalog.findLaunchSpec(slug, stackProfile)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no published challenge with this slug and stack."));
    }

    public LaunchSpec launchSpec(UUID versionId, String stackProfile) {
        return catalog.findLaunchSpec(versionId, stackProfile)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no such version with this stack."));
    }

    public CurrentVersion currentVersion(String slug) {
        return catalog.findCurrentVersion(slug)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no published challenge with this slug."));
    }

    public ChallengeDetails get(String slug) {
        return catalog.findPublishedBySlug(slug)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHALLENGE_NOT_FOUND",
                        "Challenge not found", "There is no published challenge with this slug."));
    }
}
