package dev.devassess.workspace.app;

import dev.devassess.platform.events.UuidV7;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import java.time.Duration;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Suspends sandboxes that nobody uses, and keeps the warm pools filled (design 03 §7 and §13). */
@Component
class Housekeeping {

    private static final Logger log = LoggerFactory.getLogger(Housekeeping.class);
    private static final Duration MAX_WARM_AGE = Duration.ofHours(6);

    private final SandboxStore sandboxes;
    private final NodeStore nodes;
    private final Duration idleLimit;

    Housekeeping(SandboxStore sandboxes, NodeStore nodes, @Value("${devassess.idle-limit:20m}") Duration idleLimit) {
        this.sandboxes = sandboxes;
        this.nodes = nodes;
        this.idleLimit = idleLimit;
    }

    @Scheduled(fixedDelay = 10_000)
    @SchedulerLock(name = "suspend-idle")
    void suspendIdle() {
        int count = sandboxes.suspendIdle(idleLimit);
        if (count > 0) {
            log.info("Suspending {} sandboxes that nobody used for {}", count, idleLimit);
        }
    }

    /** A warm sandbox is a started container without files. A session then only needs the files. */
    @Scheduled(fixedDelay = 5_000)
    @SchedulerLock(name = "warm-pools")
    void fillWarmPools() {
        sandboxes.destroyUselessWarm(MAX_WARM_AGE);
        for (SandboxStore.Pool pool : sandboxes.pools()) {
            // One at a time per stack, and never while a person waits for memory
            if (pool.ready() + pool.starting() < pool.target() && pool.starting() == 0
                    && !sandboxes.somebodyWaits() && !nodes.candidates(pool.reservedMb()).isEmpty()) {
                sandboxes.insert(new Sandbox(UuidV7.create(), null, null, pool.stackProfile(), pool.imageDigest(), null,
                        null, null, null, SandboxState.CREATING, pool.reservedMb(), pool.limitMb(), null, null, null,
                        false, false, null, null, null, null, null, null, null, false));
            }
        }
    }
}
