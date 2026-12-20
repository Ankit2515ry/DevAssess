package dev.devassess.grading.cli;

import dev.devassess.grading.engine.Archives;
import dev.devassess.grading.model.InvalidManifest;
import dev.devassess.grading.model.Manifest;
import dev.devassess.grading.model.ManifestReader;
import dev.devassess.grading.model.Patterns;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A challenge folder that is packed and ready (design 04 §2).
 *
 * @param starters one archive per stack profile
 * @param hidden one archive with the hidden tests of every stack and the black-box tests
 * @param contentHash everything that candidates can see. A change means a new version.
 * @param validationKey everything that can change the result of the validation, except the images
 */
record ChallengePackage(Path folder, Manifest manifest, JsonNode manifestJson, Map<String, Packed> starters,
        Packed hidden, Packed ticket, String contentHash, String validationKey) {

    private static final long MAX_STARTER_BYTES = 10 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

    record Packed(Path file, String sha256) {

        static Packed of(Path file) throws IOException {
            return new Packed(file, Archives.sha256(file));
        }
    }

    /** @param out where the archives go */
    static ChallengePackage read(Path folder, Path out) throws IOException {
        String text = Files.readString(folder.resolve("challenge.config.json"));
        Manifest manifest = ManifestReader.read(text);
        checkFiles(folder, manifest);
        Files.createDirectories(out);

        Map<String, Packed> starters = new TreeMap<>();
        Map<String, Path> hiddenFolders = new TreeMap<>();
        Map<String, Path> references = new TreeMap<>();
        for (var entry : manifest.stacks().entrySet()) {
            Manifest.Stack stack = entry.getValue();
            Path starter = out.resolve("starter-" + entry.getKey() + ".tar.zst");
            Archives.pack(Map.of("", folder.resolve(stack.starterDir())), starter);
            starters.put(entry.getKey(), Packed.of(starter));
            if (stack.grading().mode().inProcess()) {
                hiddenFolders.put(entry.getKey(), folder.resolve(stack.grading().hiddenTestsDir()));
            }
            references.put(entry.getKey(), folder.resolve(stack.referenceDir()));
        }
        if (manifest.blackBox() != null) {
            hiddenFolders.put("blackbox", folder.resolve(manifest.blackBox().suiteDir()));
        }
        Archives.pack(hiddenFolders, out.resolve("hidden.tar.zst"));
        Archives.pack(references, out.resolve("references.tar.zst"));
        Packed hidden = Packed.of(out.resolve("hidden.tar.zst"));
        Packed ticket = Packed.of(folder.resolve("ticket.md"));

        ObjectNode json = (ObjectNode) JSON.readTree(text);
        ObjectNode visible = json.deepCopy();
        visible.remove(List.of("scoring", "validation"));
        StringBuilder content = new StringBuilder(sorted(visible)).append(ticket.sha256());
        starters.forEach((stack, packed) -> content.append(stack).append(packed.sha256()));
        String contentHash = sha256(content.toString());
        String validationKey = sha256(contentHash + sorted(json) + hidden.sha256()
                + Archives.sha256(out.resolve("references.tar.zst")));
        return new ChallengePackage(folder, manifest, json, starters, hidden, ticket, contentHash, validationKey);
    }

    /** Checks that need no containers. Reports all problems together. */
    private static void checkFiles(Path folder, Manifest manifest) throws IOException {
        List<String> problems = new ArrayList<>();
        if (!folder.getFileName().toString().equals(manifest.slug())) {
            problems.add("The folder must have the name of the slug: " + manifest.slug());
        }
        if (!Files.isRegularFile(folder.resolve("ticket.md"))) {
            problems.add("ticket.md is missing");
        }
        for (var entry : manifest.stacks().entrySet()) {
            Manifest.Stack stack = entry.getValue();
            checkFolder(folder, stack.starterDir(), problems);
            if (stack.grading().mode().inProcess()) {
                checkFolder(folder, stack.grading().hiddenTestsDir(), problems);
            }
            if (checkFolder(folder, stack.referenceDir(), problems)) {
                for (String file : Archives.files(folder.resolve(stack.referenceDir()))) {
                    if (!Patterns.anyPath(stack.editable(), file) || Patterns.anyPath(stack.deny(), file)) {
                        problems.add(entry.getKey() + ": the reference changes " + file
                                + ", but candidates may not edit it");
                    }
                }
            }
            if (problems.isEmpty()) {
                long bytes = 0;
                for (String file : Archives.files(folder.resolve(stack.starterDir()))) {
                    bytes += Files.size(folder.resolve(stack.starterDir()).resolve(file));
                }
                if (bytes > MAX_STARTER_BYTES) {
                    problems.add(entry.getKey() + ": the starter is larger than 10 MB");
                }
            }
        }
        if (manifest.blackBox() != null) {
            checkFolder(folder, manifest.blackBox().suiteDir(), problems);
        }
        if (!problems.isEmpty()) {
            throw new InvalidManifest(problems);
        }
    }

    private static boolean checkFolder(Path folder, String name, List<String> problems) {
        Path path = folder.resolve(name).normalize();
        boolean good = path.startsWith(folder) && Files.isDirectory(path);
        if (!good) {
            problems.add("There is no folder " + name);
        }
        return good;
    }

    /** The order of the fields must not matter for the hash. */
    private static String sorted(JsonNode node) {
        return JSON.writeValueAsString(JSON.treeToValue(node, Object.class));
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
