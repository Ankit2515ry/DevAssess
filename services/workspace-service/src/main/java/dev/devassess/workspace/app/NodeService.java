package dev.devassess.workspace.app;

import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Compares what a host reports with what the database says, and corrects it (design 03 §5). */
@Service
public class NodeService {

    public record ReportedSandbox(UUID id, boolean running, Instant createdAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(NodeService.class);
    /** A new container may be a little ahead of the database. */
    private static final Duration GRACE = Duration.ofMinutes(2);

    private final NodeStore nodes;
    private final SandboxStore sandboxes;

    NodeService(NodeStore nodes, SandboxStore sandboxes) {
        this.nodes = nodes;
        this.sandboxes = sandboxes;
    }

    /** @return sandboxes that the host should remove */
    public List<UUID> heartbeat(String nodeId, String zone, String agentUrl, int capacityMb, int usedMb,
            List<ReportedSandbox> reported) {
        nodes.heartbeat(nodeId, zone, agentUrl, capacityMb, usedMb);

        int repaired = sandboxes.repairMissing(nodeId,
                reported.stream().filter(ReportedSandbox::running).map(ReportedSandbox::id).toList());
        if (repaired > 0) {
            log.warn("{} sandboxes are not running on {}. Starting them again", repaired, nodeId);
        }

        Set<UUID> living = new HashSet<>(sandboxes.living(reported.stream().map(ReportedSandbox::id).toList()));
        Instant old = Instant.now().minus(GRACE);
        return reported.stream().filter(s -> !living.contains(s.id()) && s.createdAt().isBefore(old))
                .map(ReportedSandbox::id).toList();
    }

    @Scheduled(fixedRate = 10_000)
    @SchedulerLock(name = "silent-nodes")
    void markSilentNodesDown() {
        int down = nodes.markSilentNodesDown();
        if (down > 0) {
            log.warn("{} hosts stopped sending heartbeats", down);
        }
    }
}
