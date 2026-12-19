package dev.devassess.assessment.domain;

/** Design 02 §9.1 shows the allowed steps between these. */
public enum SessionStatus {
    PROVISIONING, ACTIVE, SUBMITTING, EXPIRING, COMPLETED, FAILED, ABANDONED
}
