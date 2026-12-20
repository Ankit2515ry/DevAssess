package dev.devassess.identity.api;

import dev.devassess.identity.infra.persistence.AuditStore;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuditController {

    private static final int PAGE_SIZE = 50;

    private final AuditStore audit;

    AuditController(AuditStore audit) {
        this.audit = audit;
    }

    /** @param before the id of the last entry that the page shows already */
    @GetMapping("/api/v1/admin/audit")
    @PreAuthorize("hasRole('ADMIN')")
    List<AuditStore.Entry> page(@RequestParam(required = false) UUID before) {
        return audit.page(before, PAGE_SIZE);
    }
}
