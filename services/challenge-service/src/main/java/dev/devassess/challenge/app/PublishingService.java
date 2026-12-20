package dev.devassess.challenge.app;

import dev.devassess.challenge.domain.GradingSpec;
import dev.devassess.challenge.domain.NewVersion;
import dev.devassess.challenge.infra.persistence.PublishingStore;
import dev.devassess.challenge.infra.persistence.PublishingStore.Version;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.InvalidManifest;
import dev.devassess.grading.model.Manifest;
import dev.devassess.grading.model.ManifestReader;
import dev.devassess.platform.web.ApiException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Registers and publishes challenges that passed the validation (design 04 §3 and §4). */
@Service
@Transactional
public class PublishingService {

    /** @param changed false if exactly this challenge was already registered */
    public record Registered(UUID versionId, int version, String status, int graderRevision, boolean changed) {
    }

    private final PublishingStore store;
    private final JsonMapper json;

    PublishingService(PublishingStore store, JsonMapper json) {
        this.store = store;
        this.json = json;
    }

    public void saveStackProfile(String id, String imageDigest, int reservationMb, int limitMb,
            String visibleTestCommand) {
        store.saveStackProfile(id, id.substring(0, id.indexOf('@')), imageDigest, reservationMb, limitMb,
                visibleTestCommand);
    }

    /**
     * Can be repeated. New content becomes a new version. If only the hidden tests or their rules
     * changed, the version stays the same and gets a new grader revision.
     */
    public Registered register(String slug, NewVersion request) {
        Manifest manifest = check(slug, request);
        UUID challenge = store.lockChallenge(manifest);
        Optional<Version> existing = store.findByContent(challenge, request.contentHash());
        Version version = existing.orElseGet(() -> store.insertVersion(challenge, manifest, request));

        String expected = json.writeValueAsString(request.grader().expectedTests());
        String scoring = request.manifest().get("scoring").toString();
        Optional<Integer> same = store.findSameRevision(version.id(), request.grader().hiddenTestsSha256(), expected,
                scoring);
        int revision = same.orElseGet(() -> store.insertRevision(version.id(), request.grader(), expected, scoring));
        return new Registered(version.id(), version.version(), version.status(), revision,
                existing.isEmpty() || same.isEmpty());
    }

    public void publish(UUID versionId) {
        if (!store.publish(versionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "VERSION_NOT_FOUND", "Version not found",
                    "There is no validated version with this id.");
        }
    }

    @Transactional(readOnly = true)
    public GradingSpec grading(UUID versionId, String stackProfile) {
        var row = store.findGrading(versionId, stackProfile).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "GRADING_NOT_AVAILABLE", "Grading not available", "This version has no hidden tests for this stack."));
        Manifest manifest = ManifestReader.read(row.manifest());
        Manifest.Stack stack = manifest.stacks().get(stackProfile);
        Manifest.Scoring scoring = json.readValue(row.scoring(), Manifest.Scoring.class);
        List<ExpectedTest> expected = json.readValue(row.expectedTests(),
                json.getTypeFactory().constructCollectionType(List.class, ExpectedTest.class));
        boolean blackBox = stack.grading().mode().blackBox();
        return new GradingSpec(versionId, row.slug(), stackProfile, row.imageDigest(), row.starterKey(),
                row.starterSha256(), stack.editable(), stack.deny(), stack.grading(),
                blackBox ? store.findImage(manifest.blackBox().runnerProfile()).orElseThrow() : null,
                blackBox ? manifest.blackBox().app() : null, row.revision(), row.hiddenTestsKey(),
                row.hiddenTestsSha256(), expected, scoring.canaries(), scoring.categories());
    }

    private Manifest check(String slug, NewVersion request) {
        Manifest manifest;
        try {
            manifest = ManifestReader.read(request.manifest().toString());
        } catch (InvalidManifest e) {
            throw invalid(e.getMessage());
        }
        if (!manifest.slug().equals(slug)) {
            throw invalid("The manifest belongs to " + manifest.slug() + ".");
        }
        Set<String> stacks = request.stacks().stream().map(NewVersion.Stack::stackProfile).collect(Collectors.toSet());
        if (!stacks.equals(manifest.stacks().keySet()) || !stacks.equals(request.grader().expectedTests().keySet())) {
            throw invalid("The stacks of the manifest, the files and the expected tests are not the same.");
        }
        Set<String> profiles = new HashSet<>(stacks);
        if (manifest.blackBox() != null) {
            profiles.add(manifest.blackBox().runnerProfile());
        }
        List<String> missing = store.missingProfiles(new ArrayList<>(profiles));
        if (!missing.isEmpty()) {
            throw invalid("Unknown stack profiles: " + String.join(", ", missing) + ".");
        }
        return manifest;
    }

    private static ApiException invalid(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_CHALLENGE", "Invalid challenge", detail);
    }
}
