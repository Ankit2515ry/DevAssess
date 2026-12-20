package dev.devassess.workspace.app;

import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxReadyV1;
import dev.devassess.platform.events.SandboxRestoredV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import dev.devassess.workspace.domain.Sandbox;
import dev.devassess.workspace.domain.SandboxState;
import dev.devassess.workspace.infra.clients.AgentClient;
import dev.devassess.workspace.infra.persistence.NodeStore;
import dev.devassess.workspace.infra.persistence.SandboxStore;
import dev.devassess.workspace.infra.redis.StreamTickets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Brings sandboxes into the state that the database asks for. It looks for work in the table again
 * and again, instead of doing it inside the Kafka listener. So after a crash in any step, the work
 * simply continues. The agent accepts every request twice, which makes that safe.
 */
@Component
class Provisioner implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(Provisioner.class);
    private static final int PARALLEL = 8;
    private static final Duration LEASE = Duration.ofSeconds(150);   // longer than the calls of one step
    private static final Duration RETRY = Duration.ofSeconds(2);
    /** Shorter than the 3 minutes of assessment-service, so the user sees our reason, not a timeout. */
    private static final Duration GIVE_UP = Duration.ofMinutes(2);

    private final SandboxStore sandboxes;
    private final NodeStore nodes;
    private final AgentClient agent;
    private final Outbox outbox;
    private final StreamTickets tickets;
    private final TransactionOperations transaction;
    private final Semaphore free = new Semaphore(PARALLEL);
    private volatile boolean active;
    private volatile Thread thread;

    Provisioner(SandboxStore sandboxes, NodeStore nodes, AgentClient agent, Outbox outbox,
            StreamTickets tickets, TransactionOperations transaction) {
        this.tickets = tickets;
        this.sandboxes = sandboxes;
        this.nodes = nodes;
        this.agent = agent;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    @Override
    public void start() {
        active = true;   // before the thread starts, because it stops when this is false
        thread = Thread.ofVirtual().name("provisioner").start(this::run);
    }

    @Override
    public void stop() {
        active = false;
        Thread running = thread;
        if (running != null) {
            running.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return active;
    }

    private void run() {
        while (active) {
            try {
                free.acquire();
                Optional<Sandbox> work = Optional.empty();
                try {
                    work = sandboxes.claimWork(LEASE);
                    work.ifPresent(sandbox -> Thread.ofVirtual().name("sandbox-" + sandbox.id()).start(() -> {
                        try {
                            process(sandbox);
                        } finally {
                            free.release();
                        }
                    }));
                } finally {
                    if (work.isEmpty()) {
                        free.release();
                    }
                }
                if (work.isEmpty()) {
                    Thread.sleep(500);
                }
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                if (!active) {
                    return;
                }
                log.warn("Could not look for work: {}", e.toString());
                try {
                    Thread.sleep(RETRY);
                } catch (InterruptedException stop) {
                    return;
                }
            }
        }
    }

    private void process(Sandbox sandbox) {
        try {
            switch (sandbox.state()) {
                case DESTROYING -> destroy(sandbox);
                case SUSPENDING -> suspend(sandbox);
                default -> provision(sandbox);
            }
        } catch (RuntimeException e) {
            boolean useless = e instanceof ApiException known && known.status().is4xxClientError();
            boolean tooLate = sandbox.provisioningSince().plus(GIVE_UP).isBefore(Instant.now());
            boolean starting = sandbox.state() == SandboxState.CREATING || sandbox.state() == SandboxState.HYDRATING;
            if (starting && (useless || tooLate && !mustContinue(sandbox))) {
                fail(sandbox, e instanceof ApiException known ? known.code() : "INTERNAL_ERROR");
            } else {
                log.warn("Sandbox {} in state {}: trying again. {}", sandbox.id(), sandbox.state(), e.toString());
                for (SandboxState state : List.of(SandboxState.CREATING, SandboxState.HYDRATING,
                        SandboxState.SUSPENDING, SandboxState.DESTROYING)) {
                    sandboxes.tryAgainIn(sandbox.id(), state, RETRY);
                }
            }
        }
    }

    /**
     * The clock of a timed session is stopped while its workspace is moved. So there we never give
     * up because of the time, only when the session ends.
     */
    private static boolean mustContinue(Sandbox sandbox) {
        return sandbox.continued() && !sandbox.practice();
    }

    private void provision(Sandbox sandbox) {
        String node = sandbox.nodeId() != null ? sandbox.nodeId() : place(sandbox);
        if (node == null) {
            boolean tooLate = sandbox.provisioningSince().plus(GIVE_UP).isBefore(Instant.now());
            if (sandbox.sessionId() == null || tooLate && !mustContinue(sandbox)) {
                fail(sandbox, "NO_CAPACITY");
            } else {
                if (sandboxes.sacrificeWarm()) {
                    log.info("A warm sandbox makes room for session {}", sandbox.sessionId());
                }
                sandboxes.tryAgainIn(sandbox.id(), SandboxState.CREATING, RETRY);   // maybe one becomes free
            }
            return;
        }
        String url = nodes.agentUrl(node).orElseThrow();
        if (sandbox.state() == SandboxState.CREATING) {
            String container = agent.create(url, sandbox.id(), sandbox.imageDigest(), sandbox.limitMb());
            boolean warm = sandbox.sessionId() == null;
            if (!sandboxes.created(sandbox.id(), container, warm ? SandboxState.WARM : SandboxState.HYDRATING)
                    || warm) {
                return;   // warm: ready to wait. Or the session ended meanwhile; DESTROYING is the next work
            }
        }
        agent.hydrate(url, sandbox.id(), new AgentClient.Hydrate(sandbox.starterKey(), sandbox.starterSha256(),
                sandbox.sessionId(), sandbox.lastManifestKey(), sandbox.lastAutosaveAt()));
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.ready(sandbox.id())) {
                long seconds = sandbox.lostAt() == null ? 0
                        : Math.max(0, Duration.between(sandbox.lostAt(), Instant.now()).toSeconds());
                outbox.add(Topics.SANDBOX_EVENTS, sandbox.sessionId(), "sandbox", sandbox.id(),
                        sandbox.lostAt() == null ? new SandboxReadyV1(sandbox.sessionId(), sandbox.id())
                                : new SandboxRestoredV1(sandbox.sessionId(), sandbox.id(), seconds));
                log.info("Sandbox {} is ready on {}{}", sandbox.id(), node,
                        sandbox.lostAt() == null ? "" : ", moved after " + seconds + " s");
            }
        });
    }

    /** Reserves memory on a host. @return null if no host has enough */
    private String place(Sandbox sandbox) {
        for (String node : nodes.candidates(sandbox.reservedMb())) {
            boolean placed = Boolean.TRUE.equals(transaction.execute(tx -> {
                if (nodes.reserve(node, sandbox.reservedMb()) && sandboxes.setNode(sandbox.id(), node)) {
                    return true;
                }
                tx.setRollbackOnly();
                return false;
            }));
            if (placed) {
                return node;
            }
        }
        return null;
    }

    /**
     * Stores the work, then removes the container to free its memory. If we crash in between, the
     * next attempt stores it again, which changes nothing.
     */
    private void suspend(Sandbox sandbox) {
        String url = nodes.agentUrl(sandbox.nodeId()).orElseThrow();
        AgentClient.Saved saved;
        try {
            saved = agent.autosave(url, sandbox.id(), sandbox.sessionId());
            sandboxes.saved(sandbox.id(), saved.manifestKey(), saved.savedAt());
        } catch (ApiException e) {
            if (!e.status().equals(HttpStatus.NOT_FOUND)) {
                throw e;
            }
            // The last attempt stored and removed it already, and crashed after that
        }
        agent.destroy(url, sandbox.id());
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.suspended(sandbox.id(), null)) {
                nodes.release(sandbox.nodeId(), sandbox.reservedMb());
                log.info("Sandbox {} is suspended", sandbox.id());
            }
        });
        forgetRoute(sandbox);
    }

    private void destroy(Sandbox sandbox) {
        if (sandbox.nodeId() != null) {
            agent.destroy(nodes.agentUrl(sandbox.nodeId()).orElseThrow(), sandbox.id());
        }
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.destroyed(sandbox.id()) && sandbox.nodeId() != null) {
                nodes.release(sandbox.nodeId(), sandbox.reservedMb());
            }
        });
        forgetRoute(sandbox);
    }

    private void forgetRoute(Sandbox sandbox) {
        try {
            tickets.forget(sandbox.id());
        } catch (DataAccessException e) {
            log.debug("The route of {} stays until it expires: {}", sandbox.id(), e.toString());
        }
    }

    private void fail(Sandbox sandbox, String reason) {
        transaction.executeWithoutResult(tx -> {
            Sandbox now = sandboxes.find(sandbox.id()).orElseThrow();   // it may have a host since we read it
            boolean keepSession = sandbox.continued() && sandbox.practice();
            boolean changed = keepSession ? sandboxes.suspended(sandbox.id(), reason)   // the work is still saved
                    : sandboxes.failed(sandbox.id(), reason);
            if (!changed) {
                return;
            }
            log.warn("Sandbox {} failed: {}", sandbox.id(), reason);
            if (now.nodeId() != null) {
                nodes.release(now.nodeId(), now.reservedMb());
            }
            if (!keepSession && sandbox.sessionId() != null) {
                outbox.add(Topics.SANDBOX_EVENTS, sandbox.sessionId(), "sandbox", sandbox.id(),
                        new SandboxFailedV1(sandbox.sessionId(), sandbox.id(), reason));
            }
        });
        // A container that was created anyway is removed through the next heartbeats
    }
}
