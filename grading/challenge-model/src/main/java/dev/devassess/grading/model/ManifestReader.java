package dev.devassess.grading.model;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Reads a manifest and checks it: first against the JSON Schema, then the rules between fields. */
public final class ManifestReader {

    private static final Schema SCHEMA = schema();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ManifestReader() {
    }

    /** @throws InvalidManifest with every problem, not only the first one */
    public static Manifest read(String json) {
        List<String> problems = new ArrayList<>();
        try {
            SCHEMA.validate(json, InputFormat.JSON).forEach(error -> problems.add(error.toString()));
        } catch (RuntimeException e) {
            throw new InvalidManifest(List.of("This is not valid JSON: " + e.getMessage()));
        }
        if (!problems.isEmpty()) {
            throw new InvalidManifest(problems);
        }
        Manifest manifest = withDefaults(JSON.readValue(json, Manifest.class));
        check(manifest, problems);
        if (!problems.isEmpty()) {
            throw new InvalidManifest(problems);
        }
        return manifest;
    }

    private static void check(Manifest manifest, List<String> problems) {
        manifest.stacks().forEach((profile, stack) -> {
            Manifest.Grading grading = stack.grading();
            if (grading.mode().inProcess() && (grading.hiddenTestsDir() == null || grading.testCommand() == null
                    || grading.reports() == null)) {
                problems.add(profile + ": tests inside the build need hiddenTestsDir, testCommand and reports");
            }
            if (grading.mode().blackBox() && (grading.startCommand() == null || manifest.blackBox() == null)) {
                problems.add(profile + ": black-box tests need startCommand, and blackBox at the top level");
            }
        });
        for (Manifest.Rule rule : manifest.scoring().rules()) {
            if (!manifest.scoring().categories().containsKey(rule.category())) {
                problems.add("The rule " + rule.match() + " uses the unknown category " + rule.category());
            }
        }
    }

    private static Manifest withDefaults(Manifest m) {
        Map<String, Manifest.Stack> stacks = new java.util.LinkedHashMap<>();
        m.stacks().forEach((profile, s) -> stacks.put(profile, new Manifest.Stack(s.starterDir(), s.referenceDir(),
                s.editable(), s.deny() == null ? List.of() : s.deny(), s.grading())));
        Manifest.Scoring scoring = new Manifest.Scoring(m.scoring().categories(), m.scoring().rules(),
                m.scoring().canaries(),
                m.scoring().displayNames() == null ? Map.of() : m.scoring().displayNames());
        Manifest.Validation validation = m.validation() == null ? new Manifest.Validation(5, 180, 30) : m.validation();
        return new Manifest(m.schemaVersion(), m.slug(), m.title(), m.difficulty(),
                m.tags() == null ? List.of() : m.tags(), m.timeLimitMinutes(), m.aiPolicy(), stacks, m.blackBox(),
                scoring, validation);
    }

    private static Schema schema() {
        try (InputStream in = ManifestReader.class.getResourceAsStream("/schemas/challenge.config.v1.json")) {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(new String(in.readAllBytes(), StandardCharsets.UTF_8), InputFormat.JSON);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
