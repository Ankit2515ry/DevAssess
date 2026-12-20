package dev.devassess.grading.engine;

import dev.devassess.grading.model.Patterns;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the project that is graded: the original starter files first, then only those files of the
 * candidate that the challenge allows (design 04 §6.2). So a changed pom.xml or a file that steers
 * the test engine never gets in.
 */
final class CleanRoom {

    private CleanRoom() {
    }

    /** @return changes of the candidate that do not count, to tell them */
    static List<String> assemble(Path starter, Path candidate, Path work, List<String> editable, List<String> deny)
            throws IOException {
        copyAll(starter, work);
        List<String> ignored = new ArrayList<>();
        Set<String> fromCandidate = new HashSet<>(Archives.files(candidate));
        for (String file : fromCandidate) {
            Path source = candidate.resolve(file);
            Path original = starter.resolve(file);
            if (allowed(file, editable, deny)) {
                copy(source, work.resolve(file));
            } else if (!Files.isRegularFile(original) || Files.mismatch(source, original) != -1) {
                ignored.add(file);
            }
        }
        for (String file : Archives.files(starter)) {
            if (!fromCandidate.contains(file)) {
                if (allowed(file, editable, deny)) {
                    Files.delete(work.resolve(file));
                } else {
                    ignored.add(file);
                }
            }
        }
        ignored.sort(null);
        return ignored;
    }

    static boolean allowed(String file, List<String> editable, List<String> deny) {
        return Patterns.anyPath(editable, file) && !Patterns.anyPath(deny, file);
    }

    static void copyAll(Path from, Path to) throws IOException {
        Files.createDirectories(to);
        for (String file : Archives.files(from)) {
            copy(from.resolve(file), to.resolve(file));
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        if (Files.isDirectory(to)) {
            // The candidate replaced a folder of the starter by a file with the same name
            throw new Archives.UnsafeArchive("A file has the name of a folder: " + to.getFileName());
        }
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }
}
