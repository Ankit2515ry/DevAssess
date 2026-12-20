package dev.devassess.grading.model;

import java.util.List;

public class InvalidManifest extends RuntimeException {

    private final List<String> problems;

    public InvalidManifest(List<String> problems) {
        super("challenge.config.json: " + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
