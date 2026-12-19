package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StarterArchiveTest {

    private static final UUID ID = UUID.randomUUID();

    @TempDir
    private Path temp;
    private WorkspaceFiles files;

    @BeforeEach
    void setUp() throws IOException {
        files = new WorkspaceFiles(temp.resolve("data"));
        files.createRoot(ID);
    }

    @Test
    void unpacksFilesAndFolders() throws IOException {
        StarterArchive.unpack(Archives.archive(tar -> {
            Archives.file(tar, "./src/A.java", "class A {}", 0644);
            Archives.file(tar, "./mvnw", "#!/bin/sh", 0755);
        }), ID, files);

        assertThat(files.root(ID).resolve("src/A.java")).hasContent("class A {}");
        assertThat(Files.isExecutable(files.root(ID).resolve("mvnw"))).isTrue();
        assertThat(Files.isExecutable(files.root(ID).resolve("src/A.java"))).isFalse();
    }

    @Test
    void refusesToLeaveTheWorkspace() throws IOException {
        byte[] archive = Archives.archive(tar -> Archives.file(tar, "../../evil.txt", "x", 0644));

        assertThatThrownBy(() -> StarterArchive.unpack(archive, ID, files)).isInstanceOf(ApiException.class);
        assertThat(temp.resolve("data/evil.txt")).doesNotExist();
        assertThat(temp.resolve("evil.txt")).doesNotExist();
    }

    @Test
    void refusesLinks() throws IOException {
        byte[] archive = Archives.archive(tar -> Archives.link(tar, "src", "/etc"));

        assertThatThrownBy(() -> StarterArchive.unpack(archive, ID, files)).hasMessageContaining("Not an ordinary file");
    }

    @Test
    void refusesAnArchiveThatGrowsTooMuch() throws IOException {
        byte[] archive = Archives.archive(tar -> Archives.file(tar, "zeros", "0".repeat(StarterArchive.MAX_BYTES + 1), 0644));
        assertThat(archive.length).isLessThan(100_000);

        assertThatThrownBy(() -> StarterArchive.unpack(archive, ID, files)).hasMessageContaining("too large");
    }
}
