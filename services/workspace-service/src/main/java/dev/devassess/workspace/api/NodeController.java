package dev.devassess.workspace.api;

import dev.devassess.workspace.app.NodeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** For node agents only. */
@RestController
class NodeController {

    record Heartbeat(@NotBlank String agentUrl, @NotBlank String zone, @Positive int capacityMb, int usedMb,
            @NotNull List<NodeService.ReportedSandbox> sandboxes) {
    }

    record Answer(List<UUID> destroy) {
    }

    private final NodeService nodes;

    NodeController(NodeService nodes) {
        this.nodes = nodes;
    }

    @PostMapping("/internal/v1/nodes/{id}/heartbeats")
    Answer heartbeat(@PathVariable String id, @Valid @RequestBody Heartbeat h) {
        return new Answer(nodes.heartbeat(id, h.zone(), h.agentUrl(), h.capacityMb(), h.usedMb(), h.sandboxes()));
    }
}
