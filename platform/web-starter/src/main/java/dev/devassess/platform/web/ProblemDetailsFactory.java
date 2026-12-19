package dev.devassess.platform.web;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import java.net.URI;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Adds the fields every DevAssess error has: type, code and traceId (design 05 §8). */
class ProblemDetailsFactory {

    private static final String TYPE_BASE = "https://docs.devassess.example/errors/";

    private final Tracer tracer;

    ProblemDetailsFactory(Tracer tracer) {
        this.tracer = tracer;
    }

    ProblemDetail create(HttpStatusCode status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        if (title != null) {
            problem.setTitle(title);
        }
        problem.setDetail(detail);
        return enrich(problem, code);
    }

    ProblemDetail enrich(ProblemDetail problem, String code) {
        problem.setType(URI.create(TYPE_BASE + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setProperty("code", code);
        Span span = tracer.currentSpan();
        if (span != null) {
            problem.setProperty("traceId", span.context().traceId());
        }
        return problem;
    }

    /** 404 becomes NOT_FOUND, 405 becomes METHOD_NOT_ALLOWED, and so on. */
    static String codeFor(HttpStatusCode status) {
        HttpStatus known = HttpStatus.resolve(status.value());
        return known != null ? known.name() : "HTTP_" + status.value();
    }
}
