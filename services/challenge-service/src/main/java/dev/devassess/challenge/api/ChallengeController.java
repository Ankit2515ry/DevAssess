package dev.devassess.challenge.api;

import dev.devassess.challenge.app.CatalogService;
import dev.devassess.challenge.domain.AiPolicy;
import dev.devassess.challenge.domain.CatalogFilter;
import dev.devassess.challenge.domain.ChallengeDetails;
import dev.devassess.challenge.domain.ChallengeSummary;
import dev.devassess.challenge.domain.Difficulty;
import dev.devassess.challenge.infra.storage.TicketStore;
import dev.devassess.platform.web.Cursor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/challenges")
@Tag(name = "Catalog", description = "Published challenges")
class ChallengeController {

    record ChallengeItem(String slug, String title, Difficulty difficulty, List<String> tags, List<String> stacks,
            int timeLimitMinutes) {

        static ChallengeItem of(ChallengeSummary c) {
            return new ChallengeItem(c.slug(), c.title(), c.difficulty(), c.tags(), c.stacks(), c.timeLimitMinutes());
        }
    }

    record ChallengePage(List<ChallengeItem> items, String nextCursor) {
    }

    /** @param editable patterns of the files that count for grading; deny are exceptions */
    record StackItem(String profile, String family, List<String> editable, List<String> deny) {
    }

    record ChallengeResponse(String slug, String title, Difficulty difficulty, List<String> tags, int version,
            int timeLimitMinutes, AiPolicy aiPolicy, List<StackItem> stacks) {

        static ChallengeResponse of(ChallengeDetails c) {
            return new ChallengeResponse(c.slug(), c.title(), c.difficulty(), c.tags(), c.version(),
                    c.timeLimitMinutes(), c.aiPolicy(),
                    c.stacks().stream().map(s -> new StackItem(s.profile(), s.family(), s.editable(), s.deny())).toList());
        }
    }

    private final CatalogService catalog;
    private final TicketStore tickets;

    ChallengeController(CatalogService catalog, TicketStore tickets) {
        this.catalog = catalog;
        this.tickets = tickets;
    }

    @GetMapping
    @Operation(summary = "List published challenges, newest first",
            description = "To get the next page, repeat the request with cursor = nextCursor. "
                    + "nextCursor is null on the last page.")
    ChallengePage list(@RequestParam(required = false) String stack,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        CatalogFilter filter = new CatalogFilter(textOrNull(stack), difficulty, textOrNull(tag));
        UUID after = StringUtils.hasText(cursor) ? Cursor.decode(cursor) : null;

        CatalogService.Page page = catalog.list(filter, after, limit);
        return new ChallengePage(page.items().stream().map(ChallengeItem::of).toList(),
                page.next() == null ? null : Cursor.encode(page.next()));
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Show one published challenge")
    ChallengeResponse get(@PathVariable String slug) {
        return ChallengeResponse.of(catalog.get(slug));
    }

    @GetMapping(path = "/{slug}/versions/{version}/ticket", produces = "text/markdown")
    @Operation(summary = "The task that the candidate gets, as Markdown")
    ResponseEntity<byte[]> ticket(@PathVariable String slug, @PathVariable int version) {
        return ResponseEntity.ok().contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .body(tickets.read(catalog.ticketKey(slug, version)));
    }

    private static String textOrNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }
}
