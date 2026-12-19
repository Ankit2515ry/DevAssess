package dev.devassess.platform.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import java.security.Principal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;

/** A tiny service that exists only in the tests and fails in every way we handle. */
@SpringBootApplication
class TestApplication {

    record Body(@NotBlank String name) {
    }

    @RestController
    static class FailingController {

        private static final Logger log = LoggerFactory.getLogger(FailingController.class);

        @GetMapping("/closed")
        void closed() {
            log.info("about to fail");
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Session is not active",
                    "Session 42 is COMPLETED.");
        }

        @GetMapping("/broken")
        void broken() {
            throw new IllegalStateException("secret database password");
        }

        @GetMapping("/limited")
        void limited(@RequestParam @Max(100) int limit) {
        }

        @GetMapping("/whoami")
        String whoami(Principal principal) {
            return principal.getName();
        }

        @GetMapping({"/api/v1/thing", "/internal/v1/thing"})
        void forUsersOrServices() {
        }

        @GetMapping("/admin")
        @PreAuthorize("hasRole('ADMIN')")
        void admin() {
        }

        @PostMapping("/body")
        void body(@Valid @RequestBody Body body) {
        }
    }

    @Component
    static class RejectingFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                FilterChain chain) throws ServletException, IOException {
            if (request.getRequestURI().equals("/filtered")) {
                response.sendError(403);
                return;
            }
            chain.doFilter(request, response);
        }
    }
}
