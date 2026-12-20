package dev.devassess.grading.model;

/** IN_PROCESS: tests inside the candidate's build. BLACK_BOX: tests that call the running application. */
public enum GradingMode {
    IN_PROCESS, BLACK_BOX, BOTH;

    public boolean inProcess() {
        return this != BLACK_BOX;
    }

    public boolean blackBox() {
        return this != IN_PROCESS;
    }
}
