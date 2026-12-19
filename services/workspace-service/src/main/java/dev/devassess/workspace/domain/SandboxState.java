package dev.devassess.workspace.domain;

/** Design 02 §9.2 shows the steps between these. */
public enum SandboxState {
    WARM, CREATING, HYDRATING, READY, SUSPENDING, SUSPENDED, LOST, DESTROYING, DESTROYED, FAILED
}
