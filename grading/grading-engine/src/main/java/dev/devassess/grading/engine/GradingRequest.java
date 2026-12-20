package dev.devassess.grading.engine;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Manifest;
import java.nio.file.Path;
import java.util.List;

/**
 * Everything the engine needs. All files are already on this computer.
 *
 * @param id part of the container names; letters, digits and -
 * @param candidate null grades the starter as it is
 * @param hiddenTests tests for the candidate's build, or null
 * @param suite the black-box tests, or null
 * @param expected the tests that must appear; empty while a challenge is being validated
 */
public record GradingRequest(String id, String image, int memoryMb, List<String> editable, List<String> deny,
        Manifest.Grading grading, Path starter, Path candidate, Path hiddenTests, Path suite, String runnerImage,
        Manifest.App app, List<ExpectedTest> expected, List<String> canaries) {
}
