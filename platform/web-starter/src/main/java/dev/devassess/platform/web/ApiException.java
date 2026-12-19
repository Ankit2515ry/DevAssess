package dev.devassess.platform.web;

import org.springframework.http.HttpStatus;

/**
 * An error the caller should see. Services throw it, and {@link ProblemDetailsHandler} turns it
 * into a Problem Details response. Never put internal information in the detail text.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;

    /**
     * @param code stable name that client code can check, for example SESSION_NOT_ACTIVE
     * @param title short text, the same for every error with this code
     * @param detail what happened this time
     */
    public ApiException(HttpStatus status, String code, String title, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }
}
