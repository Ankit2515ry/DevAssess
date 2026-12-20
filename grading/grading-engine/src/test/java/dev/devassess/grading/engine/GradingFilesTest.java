package dev.devassess.grading.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.luben.zstd.ZstdOutputStream;
import dev.devassess.grading.engine.Archives.UnsafeArchive;
import dev.devassess.grading.model.TestResult;
import dev.devassess.grading.model.TestResult.Status;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Archives, the overlay of the candidate's files, and reports. No containers. */
class GradingFilesTest {

    private static final List<String> EDITABLE = List.of("src/main/**");
    private static final List<String> DENY = List.of("**/META-INF/services/**", "**/*.jar");

    @TempDir
    private Path temp;

    @Test
    void sameFilesGiveTheSameArchive() throws IOException {
        Path folder = files("a", "src/Main.java", "class Main {}", "run.sh", "echo", "target/Main.class", "x");
        folder.resolve("run.sh").toFile().setExecutable(true);
        Archives.pack(Map.of("java", folder), temp.resolve("1.tar.zst"));
        Files.setLastModifiedTime(folder.resolve("run.sh"), java.nio.file.attribute.FileTime.fromMillis(1000));
        Archives.pack(Map.of("java", folder), temp.resolve("2.tar.zst"));

        assertThat(Archives.sha256(temp.resolve("1.tar.zst"))).isEqualTo(Archives.sha256(temp.resolve("2.tar.zst")));
        Path unpacked = temp.resolve("unpacked");
        try (InputStream in = Files.newInputStream(temp.resolve("1.tar.zst"))) {
            Archives.unpack(in, unpacked);
        }
        assertThat(Archives.files(unpacked)).containsExactly("java/run.sh", "java/src/Main.java");
        assertThat(unpacked.resolve("java/run.sh")).isExecutable();
    }

    @Test
    void refusesUnsafeArchives() throws IOException {
        TarArchiveEntry link = new TarArchiveEntry("src", TarConstants.LF_SYMLINK);
        link.setLinkName("/etc");
        TarArchiveEntry hardLink = new TarArchiveEntry("copy", TarConstants.LF_LINK);
        hardLink.setLinkName("/etc/passwd");

        for (TarArchiveEntry[] entries : new TarArchiveEntry[][] {
                {new TarArchiveEntry("../evil")}, {new TarArchiveEntry("src/../../evil")},
                {new TarArchiveEntry("/evil", true)}, {link}, {hardLink},
                {new TarArchiveEntry("device", TarConstants.LF_CHR)}, {new TarArchiveEntry("pipe", TarConstants.LF_FIFO)},
                {new TarArchiveEntry("same"), new TarArchiveEntry("same")}}) {
            assertThatThrownBy(() -> Archives.unpack(archive(entries), temp.resolve("out/in")))
                    .as(entries[0].getName()).isInstanceOf(UnsafeArchive.class);
        }
        assertThat(temp.resolve("evil")).doesNotExist();
        assertThat(temp.resolve("out/evil")).doesNotExist();
    }

    @Test
    void refusesASmallArchiveWithHugeFiles() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var tar = new TarArchiveOutputStream(new ZstdOutputStream(bytes))) {
            TarArchiveEntry entry = new TarArchiveEntry("zeros");
            entry.setSize(201L * 1024 * 1024);
            tar.putArchiveEntry(entry);
            byte[] zeros = new byte[1024 * 1024];
            for (int i = 0; i < 201; i++) {
                tar.write(zeros);
            }
            tar.closeArchiveEntry();
        }
        assertThat(bytes.size()).isLessThan(100_000);
        assertThatThrownBy(() -> Archives.unpack(new ByteArrayInputStream(bytes.toByteArray()), temp.resolve("out")))
                .isInstanceOf(UnsafeArchive.class).hasMessageContaining("too large");
    }

    @Test
    void takesOnlyAllowedFilesOfTheCandidate() throws IOException {
        Path starter = files("starter", "pom.xml", "good", "src/main/A.java", "old", "src/main/B.java", "old",
                "src/test/T.java", "good", "src/test/U.java", "good");
        Path candidate = files("candidate", "pom.xml", "BAD", "src/main/A.java", "new", "src/main/C.java", "new",
                "src/main/resources/META-INF/services/x", "BAD", "src/main/lib.jar", "BAD", "src/test/T.java", "BAD",
                "junit-platform.properties", "BAD", "target/classes/A.class", "BAD");
        Files.createSymbolicLink(candidate.resolve("src/main/link.java"), Path.of("/etc/passwd"));
        Path work = temp.resolve("work");

        List<String> ignored = CleanRoom.assemble(starter, candidate, work, EDITABLE, DENY);

        assertThat(ignored).containsExactly("junit-platform.properties", "pom.xml", "src/main/lib.jar",
                "src/main/resources/META-INF/services/x", "src/test/T.java", "src/test/U.java");
        // B was deleted by the candidate, which is allowed. U was deleted too, which is not.
        assertThat(Archives.files(work)).containsExactly("pom.xml", "src/main/A.java", "src/main/C.java",
                "src/test/T.java", "src/test/U.java");
        for (String file : List.of("pom.xml", "src/test/T.java", "src/test/U.java")) {
            assertThat(work.resolve(file)).hasContent("good");
        }
        assertThat(work.resolve("src/main/A.java")).hasContent("new");
    }

    @Test
    void readsReportsButFollowsNoLinks() throws IOException {
        String report = """
                <testsuite><testcase classname="a.b.XTest" name="works()" time="0.5"/>
                <testcase classname="a.b.XTest" name="fails" time="1,000.1"><failure message="no"/></testcase>
                <testcase classname="a.b.XTest" name="skips"><skipped/></testcase></testsuite>""";
        Path root = files("output", "reports/TEST-X.xml", report, "reports/TEST-half.xml", "<testsuite><testcase",
                "secret/S.xml", report,
                "reports/TEST-evil.xml", "<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]>"
                        + "<testsuite><testcase classname='E' name='&e;'/></testsuite>");
        Files.createSymbolicLink(root.resolve("reports/TEST-link.xml"), root.resolve("secret/S.xml"));
        Files.createSymbolicLink(root.resolve("linked"), root.resolve("secret"));

        assertThat(JUnitReports.read(root, "reports")).containsExactly(
                new TestResult("XTest#works", Status.PASSED, 500, null),
                new TestResult("XTest#fails", Status.FAILED, 1_000_100, "no"),
                new TestResult("XTest#skips", Status.SKIPPED, 0, null));
        assertThat(JUnitReports.read(root, "linked")).isEmpty();
        assertThat(JUnitReports.read(root, "missing")).isEmpty();
    }

    @Test
    void testsOfNodeAndPytestGetAnIdWithTheirFile() throws IOException {
        Path root = files("output", "reports/node.xml", """
                <testsuites><testcase classname="test" name="plain" file="/workspace/test/hidden/limits.test.js"/>
                <testsuite name="group"><testcase classname="group" name="inner" file="/w/limits.test.js"/></testsuite>
                </testsuites>""", "reports/pytest.xml", """
                <testsuites><testsuite><testcase classname="tests.hidden.test_loans" name="test_works[a.b]"/>
                </testsuite></testsuites>""");

        assertThat(JUnitReports.read(root, "reports")).extracting(TestResult::id).containsExactly(
                "limits#plain", "limits#group > inner", "test_loans#test_works[a.b]");
    }

    private InputStream archive(TarArchiveEntry... entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var tar = new TarArchiveOutputStream(new ZstdOutputStream(bytes))) {
            for (TarArchiveEntry entry : entries) {
                tar.putArchiveEntry(entry);
                tar.closeArchiveEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private Path files(String folder, String... pathsAndContents) throws IOException {
        Path root = temp.resolve(folder);
        for (int i = 0; i < pathsAndContents.length; i += 2) {
            Path file = root.resolve(pathsAndContents[i]);
            Files.createDirectories(file.getParent());
            Files.writeString(file, pathsAndContents[i + 1], StandardCharsets.UTF_8);
        }
        return root;
    }
}
