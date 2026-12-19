package dev.devassess.workspace.app;

import dev.devassess.platform.events.SandboxFailedV1;
import dev.devassess.platform.events.SandboxReadyV1;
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
import java.util.Optional;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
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
            if (sandbox.state() == SandboxState.DESTROYING) {
                destroy(sandbox);
            } else {
                provision(sandbox);
            }
        } catch (RuntimeException e) {
            boolean useless = e instanceof ApiException known && known.status().is4xxClientError();
            boolean tooLate = sandbox.provisioningSince().plus(GIVE_UP).isBefore(Instant.now());
            if (sandbox.state() != SandboxState.DESTROYING && (useless || tooLate)) {
                fail(sandbox, e instanceof ApiException known ? known.code() : "INTERNAL_ERROR");
            } else {
                log.warn("Sandbox {} in state {}: trying again. {}", sandbox.id(), sandbox.state(), e.toString());
                sandboxes.tryAgainIn(sandbox.id(), SandboxState.CREATING, RETRY);
                sandboxes.tryAgainIn(sandbox.id(), SandboxState.HYDRATING, RETRY);
                sandboxes.tryAgainIn(sandbox.id(), SandboxState.DESTROYING, RETRY);
            }
        }
    }

    private void provision(Sandbox sandbox) {
        String node = sandbox.nodeId() != null ? sandbox.nodeId() : place(sandbox);
        if (node == null) {
            if (sandbox.provisioningSince().plus(GIVE_UP).isBefore(Instant.now())) {
                fail(sandbox, "NO_CAPACITY");
            } else {
                sandboxes.tryAgainIn(sandbox.id(), SandboxState.CREATING, RETRY);   // maybe one becomes free
            }
            return;
        }
        String url = nodes.agentUrl(node).orElseThrow();
        if (sandbox.state() == SandboxState.CREATING) {
            String container = agent.create(url, sandbox.id(), sandbox.imageDigest(), sandbox.limitMb());
            if (!sandboxes.created(sandbox.id(), container)) {
                return;   // the session ended meanwhile; DESTROYING is the next piece of work
            }
        }
        agent.hydrate(url, sandbox.id(), sandbox.starterKey(), sandbox.starterSha256());
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.ready(sandbox.id())) {
                outbox.add(Topics.SANDBOX_EVENTS, sandbox.sessionId(), "sandbox", sandbox.id(),
                        new SandboxReadyV1(sandbox.sessionId(), sandbox.id()));
                log.info("Sandbox {} is ready on {}", sandbox.id(), node);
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

    private void destroy(Sandbox sandbox) {
        if (sandbox.nodeId() != null) {
            agent.destroy(nodes.agentUrl(sandbox.nodeId()).orElseThrow(), sandbox.id());
        }
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.destroyed(sandbox.id()) && sandbox.nodeId() != null) {
                nodes.release(sandbox.nodeId(), sandbox.reservedMb());
            }
        });
        try {
            tickets.forget(sandbox.id());
        } catch (DataAccessException e) {
            log.debug("The route of {} stays until it expires: {}", sandbox.id(), e.toString());
        }
    }

    private void fail(Sandbox sandbox, String reason) {
        transaction.executeWithoutResult(tx -> {
            if (sandboxes.failed(sandbox.id(), reason)) {
                log.warn("Sandbox {} failed: {}", sandbox.id(), reason);
                sandboxes.findBySession(sandbox.sessionId()).filter(s -> s.nodeId() != null)
                        .ifPresent(s -> nodes.release(s.nodeId(), s.reservedMb()));
                outbox.add(Topics.SANDBOX_EVENTS, sandbox.sessionId(), "sandbox", sandbox.id(),
                        new SandboxFailedV1(sandbox.sessionId(), sandbox.id(), reason));
            }
        });
        // A container that was created anyway is removed through the next heartbeats
    }
}
