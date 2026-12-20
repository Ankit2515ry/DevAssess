package dev.devassess.grading.cli;

import dev.devassess.grading.engine.Containers;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/** The images in stacks/, as they exist on this computer. dev/challenge.sh builds them. */
final class StackProfiles {

    /** @param image exact id of the image, so a later build does not change running work */
    record Profile(String id, String family, int reservationMb, int limitMb, String visibleTestCommand,
            String image) {
    }

    private StackProfiles() {
    }

    static Map<String, Profile> read(Path stacks, Containers containers) throws IOException {
        JsonMapper json = new JsonMapper();
        Map<String, Profile> profiles = new TreeMap<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(stacks, path ->
                Files.exists(path.resolve("stack.json")))) {
            for (Path folder : files) {
                Profile p = json.readValue(Files.readString(folder.resolve("stack.json")), Profile.class);
                String tag = "devassess-stacks/" + p.id().replace('@', ':');
                String image;
                try {
                    image = containers.digest(tag);
                } catch (RuntimeException e) {
                    throw new IOException("The image " + tag + " is missing. Run: dev/challenge.sh images", e);
                }
                profiles.put(p.id(), new Profile(p.id(), p.family(), p.reservationMb(), p.limitMb(),
                        p.visibleTestCommand(), image));
            }
        }
        return profiles;
    }
}
