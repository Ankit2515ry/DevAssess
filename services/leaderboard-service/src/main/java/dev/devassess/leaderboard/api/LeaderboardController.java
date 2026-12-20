package dev.devassess.leaderboard.api;

import dev.devassess.leaderboard.app.LeaderboardService;
import dev.devassess.leaderboard.app.LeaderboardService.MyRank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.DigestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LeaderboardController {

    private final LeaderboardService leaderboard;

    LeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    /**
     * Browsers ask every 10 seconds. The ETag is a short name of the content: if the browser has it
     * already, Spring answers 304 without a body.
     */
    @GetMapping(path = "/api/v1/contests/{slug}/leaderboard", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> page(@PathVariable String slug,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
        String body = leaderboard.page(slug, page);
        return ResponseEntity.ok().cacheControl(CacheControl.noCache().cachePrivate())
                .eTag("\"" + DigestUtils.md5DigestAsHex(body.getBytes(StandardCharsets.UTF_8)) + "\"").body(body);
    }

    @GetMapping("/api/v1/contests/{slug}/leaderboard/me")
    MyRank mine(@PathVariable String slug, @AuthenticationPrincipal Jwt user) {
        return leaderboard.mine(slug, UUID.fromString(user.getSubject()));
    }
}
