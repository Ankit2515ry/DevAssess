package dev.devassess.agent;

import java.lang.management.ManagementFactory;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Tells workspace-service every few seconds that this host is alive and what runs on it. The answer
 * names containers that should not exist any more, for example after a crash.
 */
@Component
class Heartbeat {

    /**
     * @param idleSeconds how long nobody has used it
     * @param manifestKey the newest autosave; null if there is none
     */
    record Sandbox(UUID id, boolean running, Instant createdAt, long idleSeconds, String manifestKey,
            Instant savedAt) {
    }

    record Report(URI agentUrl, String zone, int capacityMb, int usedMb, List<Sandbox> sandboxes) {
    }

    record Answer(List<UUID> destroy) {
    }

    private static final Logger log = LoggerFactory.getLogger(Heartbeat.class);

    private final Sandboxes sandboxes;
    private final AgentProperties agent;
    private final Autosaves autosaves;
    private final Activity activity;
    private final RestClient http;
    private boolean failing;

    Heartbeat(Sandboxes sandboxes, AgentProperties agent, Autosaves autosaves, Activity activity) {
        this.autosaves = autosaves;
        this.activity = activity;
        this.sandboxes = sandboxes;
        this.agent = agent;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().requestFactory(requests).baseUrl(agent.workspaceService())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + agent.secret()).build();
    }

    @Scheduled(fixedDelayString = "${devassess.agent.heartbeat-interval}")
    void send() {
        try {
            Answer answer = http.post().uri("/internal/v1/nodes/{id}/heartbeats", agent.nodeId())
                    .body(new Report(agent.url(), agent.zone(), agent.capacityMb(), usedMb(),
                            sandboxes.list().stream().map(this::describe).toList()))
                    .retrieve().body(Answer.class);
            if (failing) {
                failing = false;
                log.info("workspace-service answers again");
            }
            for (UUID id : answer.destroy()) {
                log.info("Removing sandbox {}, which is not needed any more", id);
                sandboxes.destroy(id);
            }
        } catch (Exception e) {
            if (!failing) {
                failing = true;
                log.warn("Heartbeat failed. Trying again every few seconds: {}", e.toString());
            }
        }
    }

    private Sandbox describe(Sandboxes.Running sandbox) {
        Autosaves.Saved saved = autosaves.saved(sandbox.id());
        return new Sandbox(sandbox.id(), sandbox.running(), sandbox.createdAt(), activity.idleSeconds(sandbox.id()),
                saved == null ? null : saved.manifestKey(), saved == null ? null : saved.savedAt());
    }

    private static int usedMb() {
        var system = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return (int) ((system.getTotalMemorySize() - system.getFreeMemorySize()) >> 20);
    }
}
