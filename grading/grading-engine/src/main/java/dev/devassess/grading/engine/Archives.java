package dev.devassess.grading.engine;

import com.github.luben.zstd.ZstdInputStream;
import com.github.luben.zstd.ZstdOutputStream;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;

/** Packs folders into .tar.zst files, and unpacks archives that nobody should trust (design 04 §6.1). */
public final class Archives {

    private static final int MAX_FILES = 5000;
    private static final long MAX_BYTES = 200L * 1024 * 1024;
    /** Results of a build. They never belong to a challenge or a submission. */
    private static final Set<String> BUILD_FOLDERS =
            Set.of("target", "build", "node_modules", "__pycache__", ".venv", ".rj", ".git", ".build");

    /** The archive contains something that an honest archive never contains. */
    public static class UnsafeArchive extends IOException {

        public UnsafeArchive(String message) {
            super(message);
        }
    }

    private Archives() {
    }

    /**
     * The same files always give the same archive, byte by byte: fixed order, times and owners.
     *
     * @param folders name inside the archive ("" for the top) and the folder to pack
     */
    public static void pack(Map<String, Path> folders, Path archive) throws IOException {
        Map<String, Path> files = new TreeMap<>();
        for (var folder : folders.entrySet()) {
            for (String file : files(folder.getValue())) {
                files.put(folder.getKey().isEmpty() ? file : folder.getKey() + "/" + file,
                        folder.getValue().resolve(file));
            }
        }
        try (OutputStream out = Files.newOutputStream(archive);
                var tar = new TarArchiveOutputStream(new ZstdOutputStream(new BufferedOutputStream(out)))) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            for (var file : files.entrySet()) {
                var entry = new TarArchiveEntry(file.getKey());
                entry.setSize(Files.size(file.getValue()));
                entry.setModTime(0);
                entry.setMode(Files.isExecutable(file.getValue()) ? 0755 : 0644);
                tar.putArchiveEntry(entry);
                Files.copy(file.getValue(), tar);
                tar.closeArchiveEntry();
            }
        }
    }

    /** Accepts only ordinary files and folders inside the target. Anything else is an attack or a bug. */
    public static void unpack(InputStream archive, Path target) throws IOException {
        Path root = Files.createDirectories(target).toRealPath();
        long total = 0;
        int count = 0;
        try (var tar = new TarArchiveInputStream(new ZstdInputStream(new BufferedInputStream(archive)))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                Path path = root.resolve(entry.getName()).normalize();
                if (!path.startsWith(root) || entry.getName().startsWith("/")) {
                    throw new UnsafeArchive("The path leaves the folder: " + entry.getName());
                }
                if (++count > MAX_FILES) {
                    throw new UnsafeArchive("Too many files");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else if (entry.getLinkFlag() == TarConstants.LF_NORMAL || entry.getLinkFlag() == TarConstants.LF_OLDNORM) {
                    if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                        throw new UnsafeArchive("The same path twice: " + entry.getName());
                    }
                    Files.createDirectories(path.getParent());
                    // Do not trust the size in the header: a small archive can unpack to gigabytes
                    total += copy(tar, path, MAX_BYTES - total);
                    path.toFile().setExecutable((entry.getMode() & 0100) != 0);
                } else {
                    throw new UnsafeArchive("Not an ordinary file: " + entry.getName());
                }
            }
        }
    }

    private static long copy(InputStream in, Path path, long max) throws IOException {
        long copied = 0;
        byte[] buffer = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(path)) {
            for (int n; (n = in.read(buffer)) > 0; ) {
                copied += n;
                if (copied > max) {
                    throw new UnsafeArchive("The files are too large");
                }
                out.write(buffer, 0, n);
            }
        }
        return copied;
    }

    /** All ordinary files below the folder, with / between names. Never follows links. */
    public static List<String> files(Path folder) throws IOException {
        List<String> files = new ArrayList<>();
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attributes) {
                return !path.equals(folder) && BUILD_FOLDERS.contains(path.getFileName().toString())
                        ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                if (attributes.isRegularFile()) {
                    files.add(folder.relativize(path).toString());
                }
                return FileVisitResult.CONTINUE;
            }
        });
        files.sort(null);
        return files;
    }

    public static String sha256(Path file) throws IOException {
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
