package dev.devassess.agent;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.FileSystemUtils;

/** The tricks of design 03 §8.2: nothing outside the workspace may be read or changed. */
class WorkspaceFilesTest {

    private static final UUID ID = UUID.randomUUID();

    @TempDir
    private Path temp;
    private Path outside;
    private Path root;
    private WorkspaceFiles files;

    @BeforeEach
    void setUp() throws IOException {
        outside = Files.createDirectory(temp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "secret");
        files = new WorkspaceFiles(temp.resolve("data"));
        files.createRoot(ID);
        root = files.root(ID);
    }

    @Test
    void writesAndReadsFilesInNewFolders() throws IOException {
        var written = files.write(ID, "src/main/Ä b.txt", bytes("one"), null);

        assertThat(written.created()).isTrue();
        assertThat(files.read(ID, "src/main/Ä b.txt").bytes()).isEqualTo(bytes("one"));
        assertThat(files.read(ID, "src/main/Ä b.txt").sha256()).isEqualTo(written.sha256());
        assertThat(root.resolve("src/main/Ä b.txt")).hasContent("one");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../etc/passwd", "/etc/passwd", "a/../b", "./a", "a//b", "", "a/", "a\u0000b", ".."})
    void refusesUnusualPaths(String path) {
        assertCode(() -> files.read(ID, path), "INVALID_PATH");
        assertCode(() -> files.write(ID, path, bytes("x"), null), "INVALID_PATH");
        assertCode(() -> files.delete(ID, path, null), "INVALID_PATH");
    }

    @Test
    void neverFollowsALinkToAFile() throws IOException {
        Files.createSymbolicLink(root.resolve("notes.txt"), outside.resolve("secret.txt"));

        assertCode(() -> files.read(ID, "notes.txt"), "NOT_A_FILE");
        assertCode(() -> files.write(ID, "notes.txt", bytes("x"), null), "VERSION_REQUIRED");
        assertCode(() -> files.write(ID, "notes.txt", bytes("x"), "0".repeat(64)), "NOT_A_FILE");
        assertThat(files.tree(ID).entries()).extracting(WorkspaceFiles.Entry::type).containsExactly("other");

        files.delete(ID, "notes.txt", null);   // removes the link only
        assertThat(outside.resolve("secret.txt")).hasContent("secret");
    }

    @Test
    void neverFollowsALinkToAFolder() throws IOException {
        Files.createSymbolicLink(root.resolve("src"), outside);

        assertCode(() -> files.read(ID, "src/secret.txt"), "PATH_NOT_USABLE");
        assertCode(() -> files.write(ID, "src/new.txt", bytes("x"), null), "PATH_NOT_USABLE");
        assertCode(() -> files.write(ID, "src/a/b/new.txt", bytes("x"), null), "PATH_NOT_USABLE");
        assertCode(() -> files.delete(ID, "src/secret.txt", "x"), "PATH_NOT_USABLE");
        files.write(ID, "mine.txt", bytes("x"), null);
        assertCode(() -> files.move(ID, "mine.txt", "src/mine.txt"), "PATH_NOT_USABLE");
        files.delete(ID, "src", null);
        assertThat(outside).isDirectoryContaining(p -> p.endsWith("secret.txt"));
        assertThat(outside.toFile().list()).hasSize(1);
    }

    /** A second thread swaps a folder for a link all the time, as an attacker in the container could. */
    @Test
    void swappingAFolderForALinkNeverWorks() throws Exception {
        Path real = Files.createDirectory(root.resolve("dir"));
        Files.writeString(real.resolve("secret.txt"), "harmless");
        Path link = Files.createSymbolicLink(root.resolve("link"), outside);
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger swaps = new AtomicInteger();
        Path parked = root.resolve("parked");
        Thread attacker = Thread.ofPlatform().start(() -> {
            while (!stop.get()) {
                try {
                    Files.move(real, parked);
                    Files.move(link, real);
                    swaps.incrementAndGet();
                    Files.move(real, link);
                    Files.move(parked, real);
                } catch (IOException e) {
                    // Our own write created "dir" while it was away. Remove it and go on.
                    if (Files.exists(parked) && !Files.isSymbolicLink(real)) {
                        FileSystemUtils.deleteRecursively(real.toFile());
                        real.toFile().delete();
                        parked.toFile().renameTo(real.toFile());
                    }
                }
            }
        });
        int read = 0;
        long end = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < end) {
            try {
                assertThat(new String(files.read(ID, "dir/secret.txt").bytes(), UTF_8)).isEqualTo("harmless");
                read++;
            } catch (ApiException expected) {
                // the folder was away or was a link at this moment
            }
            try {
                files.write(ID, "dir/new/file.txt", bytes("x"), null);
            } catch (ApiException expected) {
                // the same
            }
        }
        stop.set(true);
        attacker.join();
        assertThat(attacker.isAlive()).isFalse();
        assertThat(read).isGreaterThan(10);
        assertThat(swaps.get()).isGreaterThan(100);
        assertThat(outside.toFile().list()).containsExactly("secret.txt");
    }

    @Test
    @Timeout(10)
    void doesNotWaitForAPipe() throws Exception {
        new ProcessBuilder("mkfifo", root.resolve("pipe").toString()).start().waitFor();

        assertCode(() -> files.read(ID, "pipe"), "NOT_A_FILE");
    }

    @Test
    void savingNeedsTheCurrentVersion() throws IOException {
        String first = files.write(ID, "a.txt", bytes("one"), null).sha256();
        Files.writeString(root.resolve("a.txt"), "changed in the terminal");

        assertCode(() -> files.write(ID, "a.txt", bytes("two"), first), "FILE_CHANGED");
        assertCode(() -> files.write(ID, "a.txt", bytes("two"), null), "VERSION_REQUIRED");
        assertCode(() -> files.delete(ID, "a.txt", first), "FILE_CHANGED");
        assertCode(() -> files.write(ID, "gone.txt", bytes("two"), first), "FILE_CHANGED");

        files.write(ID, "a.txt", bytes("two"), files.read(ID, "a.txt").sha256());
        assertThat(root.resolve("a.txt")).hasContent("two");
    }

    @Test
    void savingKeepsTheFileExecutable() throws IOException {
        Path script = Files.writeString(root.resolve("run.sh"), "one");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwxr-xr-x"));

        files.write(ID, "run.sh", bytes("two"), files.read(ID, "run.sh").sha256());

        assertThat(Files.isExecutable(script)).isTrue();
    }

    @Test
    void refusesLargeFiles() throws IOException {
        Files.write(root.resolve("big"), new byte[WorkspaceFiles.MAX_FILE_BYTES + 1]);

        assertCode(() -> files.read(ID, "big"), "FILE_TOO_LARGE");
    }

    @Test
    void movesAndDeletes() throws IOException {
        files.write(ID, "a/b/one.txt", bytes("1"), null);
        files.write(ID, "two.txt", bytes("2"), null);

        files.move(ID, "a/b", "c/d");
        assertThat(root.resolve("c/d/one.txt")).hasContent("1");
        assertCode(() -> files.move(ID, "two.txt", "c/d/one.txt"), "FILE_EXISTS");
        assertCode(() -> files.move(ID, "c", "c/d/e"), "INVALID_PATH");
        assertCode(() -> files.move(ID, "nothing", "x"), "FILE_NOT_FOUND");

        files.delete(ID, "c", null);
        assertThat(root.resolve("c")).doesNotExist();
        assertCode(() -> files.delete(ID, "c", null), "FILE_NOT_FOUND");
    }

    @Test
    void treeIsSortedAndHidesBuildOutput() throws IOException {
        files.write(ID, "src/A.java", bytes("a"), null);
        files.write(ID, "pom.xml", bytes("p"), null);
        files.write(ID, "target/A.class", bytes("c"), null);

        WorkspaceFiles.Tree tree = files.tree(ID);

        assertThat(tree.truncated()).isFalse();
        assertThat(tree.entries()).extracting(WorkspaceFiles.Entry::path)
                .containsExactly("pom.xml", "src", "src/A.java");
        assertThat(tree.entries().getLast().sha256()).isEqualTo(WorkspaceFiles.sha256(bytes("a")));
    }

    @Test
    void deletesAWorkspaceWithLockedFolders() throws IOException {
        Path locked = Files.createDirectories(root.resolve("locked/inner"));
        Files.createSymbolicLink(root.resolve("link"), outside);
        Files.setPosixFilePermissions(locked.getParent(), PosixFilePermissions.fromString("---------"));

        files.deleteRoot(ID);

        assertThat(root).doesNotExist();
        assertThat(outside.resolve("secret.txt")).hasContent("secret");
        files.deleteRoot(ID);   // again: no error
    }

    private static void assertCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(UTF_8);
    }
}
