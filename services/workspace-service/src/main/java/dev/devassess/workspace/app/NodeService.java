package dev.devassess.workspace.app;

import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Compares what a host reports with what the database says, and corrects it (design 03 §5). */
@Service
public class NodeService {

    /**
     * @param idleSeconds how long nobody has used it; null from an older agent counts as "in use"
     * @param manifestKey the newest autosave, made at savedAt; null if there is none
     */
    public record ReportedSandbox(UUID id, boolean running, Instant createdAt, Long idleSeconds, String manifestKey,
            Instant savedAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(NodeService.class);
    /** A new container may be a little ahead of the database. */
    private static final Duration GRACE = Duration.ofMinutes(2);

    private final NodeStore nodes;
    private final SandboxStore sandboxes;
    private final ContinuationService continuation;
    private final Duration listenFirst;
    private Instant lastLook = Instant.EPOCH;     // only one thread uses these two
    private Instant listeningSince = Instant.EPOCH;

    NodeService(NodeStore nodes, SandboxStore sandboxes, ContinuationService continuation,
            @Value("${devassess.listen-first:40s}") Duration listenFirst) {
        this.continuation = continuation;
        this.listenFirst = listenFirst;
        this.nodes = nodes;
        this.sandboxes = sandboxes;
    }

    /** @return sandboxes that the host should remove */
    public List<UUID> heartbeat(String nodeId, String zone, String agentUrl, int capacityMb, int usedMb,
            List<ReportedSandbox> reported) {
        nodes.heartbeat(nodeId, zone, agentUrl, capacityMb, usedMb);

        for (ReportedSandbox s : reported) {
            sandboxes.report(s.id(), nodeId, s.idleSeconds() == null ? 0 : s.idleSeconds(), s.manifestKey(), s.savedAt());
        }
        List<UUID> running = reported.stream().filter(ReportedSandbox::running).map(ReportedSandbox::id).toList();
        sandboxes.removeDeadWarm(nodeId, running);
        int repaired = sandboxes.repairMissing(nodeId, running);
        if (repaired > 0) {
            log.warn("{} sandboxes are not running on {}. Starting them again", repaired, nodeId);
        }

        Set<UUID> living = new HashSet<>(sandboxes.living(
                reported.stream().map(ReportedSandbox::id).toList(), nodeId));
        Instant old = Instant.now().minus(GRACE);
        return reported.stream().filter(s -> !living.contains(s.id()) && s.createdAt().isBefore(old))
                .map(ReportedSandbox::id).toList();
    }

    /**
     * A silent host counts as lost, and its sandboxes move. But first we must be sure that the host
     * was silent, not we: after a start, or when the laptop was asleep, all heartbeats look old. So
     * we only judge after listening without a break for some time.
     */
    @Scheduled(fixedRate = 5_000)
    void recoverFromLostNodes() {
        Instant now = Instant.now();
        if (now.isAfter(lastLook.plusSeconds(20))) {
            listeningSince = now;
        }
        lastLook = now;
        if (now.isBefore(listeningSince.plus(listenFirst))) {
            return;
        }
        int down = nodes.markSilentNodesDown();
        if (down > 0) {
            log.warn("{} hosts stopped sending heartbeats", down);
        }
        while (continuation.recoverOne()) {
            // the next one
        }
    }
}
