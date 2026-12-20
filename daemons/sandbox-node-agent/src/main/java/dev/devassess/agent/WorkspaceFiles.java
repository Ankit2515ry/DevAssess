package dev.devassess.agent;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.github.luben.zstd.ZstdOutputStream;
import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.springframework.http.HttpStatus;

/**
 * Reads and writes workspace files from outside the container (design 03 §8).
 *
 * <p>The candidate controls what is inside a workspace. They can replace any file or folder with a
 * symbolic link to a file of this computer, even between our check and our use of it. So this class
 * never opens a long path. It opens one folder at a time, each relative to the folder that is
 * already open, and never follows links (in C: openat with O_NOFOLLOW).
 *
 * <p>Java has no such method for creating a folder. New files and folders are therefore prepared in
 * a private folder and then moved into the open target folder, which is one atomic step.
 */
class WorkspaceFiles {

    static final int MAX_FILE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_TREE_ENTRIES = 5000;
    private static final long MAX_TREE_HASHED_BYTES = 50L * 1024 * 1024;
    private static final int MAX_DEPTH = 32;

    private static final Set<String> HIDDEN_FOLDERS =
            Set.of("target", "build", "node_modules", "__pycache__", ".venv", ".rj", ".git");

    record Content(byte[] bytes, String sha256) {
    }

    record Written(String sha256, boolean created) {
    }

    /** A file compared with the starter files. */
    enum Change {
        NEW, MODIFIED
    }

    /**
     * @param type file, directory or other (links, pipes and so on, which cannot be opened)
     * @param change null if it is the same as in the starter
     */
    record Entry(String path, String type, long size, String sha256, Change change, @JsonIgnore boolean executable) {

        Entry(String path, String type, long size, String sha256, boolean executable) {
            this(path, type, size, sha256, null, executable);
        }
    }

    /** @param change NEW, MODIFIED or DELETED */
    record Difference(String path, String change) {
    }

    record Tree(List<Entry> entries, boolean truncated) {
    }

    private final Path workspaces;
    private final Path incoming;
    private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Map<String, String>> starters = new ConcurrentHashMap<>();

    WorkspaceFiles(Path dataDir) throws IOException {
        Path data = dataDir.toAbsolutePath().normalize();
        var onlyMe = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
        Files.createDirectories(data, onlyMe);
        workspaces = Files.createDirectories(data.resolve("workspaces"));
        incoming = Files.createDirectories(data.resolve("incoming"));
    }

    Path root(UUID sandbox) {
        return workspaces.resolve(sandbox.toString());
    }

    void createRoot(UUID sandbox) throws IOException {
        Files.createDirectories(root(sandbox));
    }

    /** Call it only when the container is gone, so that nobody can change the folder meanwhile. */
    void deleteRoot(UUID sandbox) throws IOException {
        Path root = root(sandbox);
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            // The candidate may have removed permissions or nested thousands of folders. These
            // two programs handle both, and they do not follow links.
            run("chmod", "-R", "u+rwX", "--", root.toString());
            run("rm", "-rf", "--", root.toString());
            if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Could not delete " + root);
            }
        }
        Files.deleteIfExists(starterHashes(sandbox));
        Files.deleteIfExists(starterArchive(sandbox));
        Files.deleteIfExists(frozen(sandbox));
        starters.remove(sandbox);
        locks.remove(sandbox);
    }

    Content read(UUID sandbox, String path) throws IOException {
        List<String> parts = parts(path);
        try (var folder = openFolder(sandbox, parts.subList(0, parts.size() - 1), false)) {
            byte[] bytes = readFile(folder, parts.getLast(), MAX_FILE_BYTES);
            return new Content(bytes, sha256(bytes));
        } catch (FileSystemException e) {
            throw explain(e);
        }
    }

    /**
     * @param expected the hash of the version that the caller has seen; null for a new file. If the
     *     file is different now, nothing is written.
     */
    Written write(UUID sandbox, String path, byte[] bytes, String expected) throws IOException {
        List<String> parts = parts(path);
        ReentrantLock lock = lock(sandbox);
        try (var folder = openFolder(sandbox, parts.subList(0, parts.size() - 1), true)) {
            String name = parts.getLast();
            boolean exists = checkVersion(folder, name, expected);
            Set<PosixFilePermission> permissions = exists ? permissions(folder, name) : null;
            moveIn(folder, name, bytes, permissions);
            return new Written(sha256(bytes), !exists);
        } catch (FileSystemException e) {
            throw explain(e);
        } finally {
            lock.unlock();
        }
    }

    /** For unpacking the starter: no version check. */
    void put(UUID sandbox, String path, byte[] bytes, boolean executable) throws IOException {
        List<String> parts = parts(path);
        try (var folder = openFolder(sandbox, parts.subList(0, parts.size() - 1), true)) {
            moveIn(folder, parts.getLast(), bytes,
                    PosixFilePermissions.fromString(executable ? "rwxr-xr-x" : "rw-r--r--"));
        } catch (FileSystemException e) {
            throw explain(e);
        }
    }

    void createFolder(UUID sandbox, String path) throws IOException {
        try (var folder = openFolder(sandbox, parts(path), true)) {
            // opening it created it
        } catch (FileSystemException e) {
            throw explain(e);
        }
    }

    void delete(UUID sandbox, String path, String expected) throws IOException {
        List<String> parts = parts(path);
        ReentrantLock lock = lock(sandbox);
        try (var folder = openFolder(sandbox, parts.subList(0, parts.size() - 1), false)) {
            String name = parts.getLast();
            BasicFileAttributes attributes = attributes(folder, name);
            if (attributes.isDirectory()) {
                deleteFolder(folder, name, 0);
            } else {
                if (attributes.isRegularFile()) {
                    checkVersion(folder, name, expected);
                }
                folder.deleteFile(Path.of(name));   // removes a link itself, never its target
            }
        } catch (FileSystemException e) {
            throw explain(e);
        } finally {
            lock.unlock();
        }
    }

    void move(UUID sandbox, String from, String to) throws IOException {
        List<String> source = parts(from);
        List<String> target = parts(to);
        if (target.size() >= source.size() && target.subList(0, source.size()).equals(source)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PATH", "Invalid path",
                    "A folder cannot be moved into itself.");
        }
        ReentrantLock lock = lock(sandbox);
        try (var sourceFolder = openFolder(sandbox, source.subList(0, source.size() - 1), false)) {
            attributes(sourceFolder, source.getLast());   // 404 if it does not exist
            try (var targetFolder = openFolder(sandbox, target.subList(0, target.size() - 1), true)) {
                if (exists(targetFolder, target.getLast())) {
                    throw new ApiException(HttpStatus.CONFLICT, "FILE_EXISTS", "File exists",
                            "There is already something at the new path.");
                }
                sourceFolder.move(Path.of(source.getLast()), targetFolder, Path.of(target.getLast()));
            }
        } catch (FileSystemException e) {
            throw explain(e);
        } finally {
            lock.unlock();
        }
    }

    /** All sandboxes that have a folder here. */
    List<UUID> all() throws IOException {
        List<UUID> found = new ArrayList<>();
        try (var children = Files.newDirectoryStream(workspaces, Files::isDirectory)) {
            for (Path child : children) {
                found.add(UUID.fromString(child.getFileName().toString()));
            }
        }
        return found;
    }

    /** What the candidate changed, compared with the starter files. */
    List<Difference> changes(UUID sandbox) throws IOException {
        Tree tree = tree(sandbox);
        Map<String, String> starter = starter(sandbox);
        Map<String, String> found = new TreeMap<>();
        Set<String> present = new HashSet<>();
        for (Entry entry : tree.entries()) {
            present.add(entry.path());
            if (entry.change() != null) {
                found.put(entry.path(), entry.change().name());
            }
        }
        if (starter != null && !tree.truncated()) {
            starter.keySet().stream().filter(path -> !present.contains(path))
                    .forEach(path -> found.put(path, "DELETED"));
        }
        return found.entrySet().stream().map(e -> new Difference(e.getKey(), e.getValue())).toList();
    }

    Tree tree(UUID sandbox) throws IOException {
        List<Entry> entries = new ArrayList<>();
        try (var root = openFolder(sandbox, List.of(), false)) {
            long[] hashed = {0};
            boolean complete = list(root, "", entries, hashed, 0);
            Map<String, String> starter = starter(sandbox);
            return new Tree(entries.stream().map(e -> compare(e, starter))
                    .sorted(Comparator.comparing(Entry::path)).toList(), !complete);
        } catch (FileSystemException e) {
            throw explain(e);
        }
    }

    /** Saves the hash of every starter file, outside the workspace, to see later what changed. */
    void rememberStarter(UUID sandbox) throws IOException {
        StringBuilder lines = new StringBuilder();
        for (Entry entry : tree(sandbox).entries()) {
            if (entry.sha256() != null) {
                lines.append(entry.sha256()).append(' ').append(entry.path()).append('\n');
            }
        }
        Files.writeString(starterHashes(sandbox), lines);
        starters.remove(sandbox);
    }

    boolean knowsStarter(UUID sandbox) {
        return Files.exists(starterHashes(sandbox));
    }

    /** The packed starter files, kept to show later what the candidate changed. */
    Path starterArchive(UUID sandbox) {
        return workspaces.resolve(sandbox + ".starter.tar.zst");
    }

    private Path starterHashes(UUID sandbox) {
        return workspaces.resolve(sandbox + ".starter");
    }

    private Map<String, String> starter(UUID sandbox) throws IOException {
        Map<String, String> known = starters.get(sandbox);
        if (known == null && Files.exists(starterHashes(sandbox))) {
            known = new HashMap<>();
            for (String line : Files.readAllLines(starterHashes(sandbox))) {
                known.put(line.substring(65), line.substring(0, 64));
            }
            starters.put(sandbox, known);
        }
        return known;
    }

    private static Entry compare(Entry entry, Map<String, String> starter) {
        if (starter == null || !entry.type().equals("file")) {
            return entry;
        }
        String original = starter.get(entry.path());
        Change change = original == null ? Change.NEW
                : original.equals(entry.sha256()) || entry.sha256() == null ? null : Change.MODIFIED;
        return new Entry(entry.path(), entry.type(), entry.size(), entry.sha256(), change, entry.executable());
    }

    /**
     * The contents of the files in one folder, for example test reports. Links and files that are
     * too large are left out. A missing folder gives an empty list.
     */
    List<byte[]> readAll(UUID sandbox, String path, String suffix, int maxFiles) throws IOException {
        List<byte[]> contents = new ArrayList<>();
        try (var folder = openFolder(sandbox, parts(path), false)) {
            for (Path child : folder) {
                String name = child.getFileName().toString();
                if (name.endsWith(suffix) && contents.size() < maxFiles) {
                    try {
                        contents.add(readFile(folder, name, MAX_FILE_BYTES));
                    } catch (FileSystemException | ApiException e) {
                        // not an ordinary file, or too large
                    }
                }
            }
        } catch (FileSystemException e) {
            // no such folder, or a link
        }
        return contents;
    }

    // ---- snapshots for submissions

    /** After this, the editor cannot change files any more. Waits for a write that is in progress. */
    void freeze(UUID sandbox) throws IOException {
        ReentrantLock lock = locks.computeIfAbsent(sandbox, id -> new ReentrantLock());
        lock.lock();
        try {
            if (!isFrozen(sandbox)) {
                Files.createFile(frozen(sandbox));
            }
        } finally {
            lock.unlock();
        }
    }

    void unfreeze(UUID sandbox) throws IOException {
        Files.deleteIfExists(frozen(sandbox));
    }

    boolean isFrozen(UUID sandbox) {
        return Files.exists(frozen(sandbox));
    }

    private Path frozen(UUID sandbox) {
        return workspaces.resolve(sandbox + ".frozen");
    }

    /**
     * Packs all ordinary files into a .tar.zst file, without build results. Pause the container
     * first. The caller deletes the archive.
     */
    Path pack(UUID sandbox, boolean strict) throws IOException {
        ReentrantLock lock = locks.computeIfAbsent(sandbox, id -> new ReentrantLock());
        lock.lock();
        Path archive = incoming.resolve(UUID.randomUUID() + ".tar.zst");
        boolean done = false;
        try (var root = openFolder(sandbox, List.of(), false);
                var tar = new TarArchiveOutputStream(new ZstdOutputStream(Files.newOutputStream(archive)))) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            tar.setAddPaxHeadersForNonAsciiNames(true);
            List<String> leftOut = new ArrayList<>();
            pack(root, "", tar, new long[2], leftOut, 0);
            if (strict && !leftOut.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SUBMISSION_TOO_LARGE", "Submission too large",
                        "Not everything can be submitted. The limits are 5 MB per file, 50 MB and 5000 files in total. "
                                + "Please delete or shrink: " + String.join(", ", leftOut.subList(0,
                                        Math.min(5, leftOut.size()))));
            }
            done = true;
        } catch (FileSystemException e) {
            throw explain(e);
        } finally {
            lock.unlock();
            if (!done) {
                Files.deleteIfExists(archive);
            }
        }
        return archive;
    }

    /** @param used number of files and bytes so far */
    private static void pack(SecureDirectoryStream<Path> folder, String prefix, TarArchiveOutputStream tar,
            long[] used, List<String> leftOut, int depth) throws IOException {
        for (Path child : folder) {
            String name = child.getFileName().toString();
            String path = prefix + name;
            byte[] bytes;
            boolean executable;
            try {
                BasicFileAttributes attributes = attributes(folder, name);
                if (attributes.isDirectory()) {
                    if (HIDDEN_FOLDERS.contains(name)) {
                        continue;
                    }
                    if (depth == MAX_DEPTH) {
                        leftOut.add(path);
                        continue;
                    }
                    try (var next = folder.newDirectoryStream(Path.of(name), LinkOption.NOFOLLOW_LINKS)) {
                        pack(next, path + "/", tar, used, leftOut, depth + 1);
                    }
                    continue;
                }
                if (!attributes.isRegularFile()) {
                    continue;   // links and pipes are never part of a submission
                }
                if (used[0] >= MAX_TREE_ENTRIES || used[1] + attributes.size() > MAX_TREE_HASHED_BYTES) {
                    leftOut.add(path);
                    continue;
                }
                bytes = readFile(folder, name, MAX_FILE_BYTES);
                executable = permissions(folder, name).contains(PosixFilePermission.OWNER_EXECUTE);
            } catch (FileSystemException | ApiException e) {
                leftOut.add(path);   // too large, or not readable
                continue;
            }
            used[0]++;
            used[1] += bytes.length;
            TarArchiveEntry entry = new TarArchiveEntry(path);
            entry.setSize(bytes.length);
            entry.setMode(executable ? 0755 : 0644);
            entry.setModTime(0);
            tar.putArchiveEntry(entry);
            tar.write(bytes);
            tar.closeArchiveEntry();
        }
    }

    // ---- one open folder at a time

    private SecureDirectoryStream<Path> openFolder(UUID sandbox, List<String> parts, boolean create)
            throws IOException {
        SecureDirectoryStream<Path> folder = open(root(sandbox));
        try {
            for (String name : parts) {
                if (create && !exists(folder, name)) {
                    createFolder(folder, name);
                }
                var next = folder.newDirectoryStream(Path.of(name), LinkOption.NOFOLLOW_LINKS);
                folder.close();
                folder = next;
            }
            return folder;
        } catch (IOException | RuntimeException e) {
            folder.close();
            throw e;
        }
    }

    private static SecureDirectoryStream<Path> open(Path folder) throws IOException {
        DirectoryStream<Path> stream = Files.newDirectoryStream(folder);
        if (stream instanceof SecureDirectoryStream<Path> secure) {
            return secure;
        }
        stream.close();
        throw new IllegalStateException("This operating system has no safe way to open folders");
    }

    private void createFolder(SecureDirectoryStream<Path> parent, String name) throws IOException {
        Path prepared = Files.createDirectory(incoming.resolve(UUID.randomUUID().toString()));
        try (var from = open(incoming)) {
            from.move(prepared.getFileName(), parent, Path.of(name));
        } catch (IOException e) {
            Files.deleteIfExists(prepared);
            if (!exists(parent, name)) {
                throw e;   // otherwise somebody else created it at the same moment, which is fine
            }
        }
    }

    private void moveIn(SecureDirectoryStream<Path> folder, String name, byte[] bytes,
            Set<PosixFilePermission> permissions) throws IOException {
        if (exists(folder, name) && attributes(folder, name).isDirectory()) {
            throw notAFile();
        }
        Path prepared = incoming.resolve(UUID.randomUUID().toString());
        try (var from = open(incoming)) {
            Files.write(prepared, bytes, StandardOpenOption.CREATE_NEW);
            if (permissions != null) {
                Files.setPosixFilePermissions(prepared, permissions);
            }
            // Replaces the old file in one step: readers see the old or the new content, never half
            from.move(prepared.getFileName(), folder, Path.of(name));
        } finally {
            Files.deleteIfExists(prepared);
        }
    }

    private static byte[] readFile(SecureDirectoryStream<Path> folder, String name, int max) throws IOException {
        BasicFileAttributes attributes = attributes(folder, name);
        if (!attributes.isRegularFile()) {   // reading a pipe would wait forever
            throw notAFile();
        }
        if (attributes.size() > max) {
            throw tooLarge();
        }
        try (SeekableByteChannel channel = folder.newByteChannel(Path.of(name),
                Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
                InputStream in = Channels.newInputStream(channel)) {
            byte[] bytes = in.readNBytes(max + 1);   // the file can grow while we read
            if (bytes.length > max) {
                throw tooLarge();
            }
            return bytes;
        }
    }

    /** @return whether the file exists */
    private static boolean checkVersion(SecureDirectoryStream<Path> folder, String name, String expected)
            throws IOException {
        if (!exists(folder, name)) {
            if (expected != null) {
                throw changed("The file does not exist any more.");
            }
            return false;
        }
        if (expected == null) {
            throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "VERSION_REQUIRED", "Version required",
                    "The file exists. Send its ETag in the header If-Match.");
        }
        if (!sha256(readFile(folder, name, MAX_FILE_BYTES)).equals(expected)) {
            throw changed("The file was changed after you opened it.");
        }
        return true;
    }

    private static void deleteFolder(SecureDirectoryStream<Path> parent, String name, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_DEEP", "Folder too deep",
                    "Delete this folder in the terminal.");
        }
        try (var folder = parent.newDirectoryStream(Path.of(name), LinkOption.NOFOLLOW_LINKS)) {
            for (Path child : folder) {
                String childName = child.getFileName().toString();
                if (attributes(folder, childName).isDirectory()) {
                    deleteFolder(folder, childName, depth + 1);
                } else {
                    folder.deleteFile(Path.of(childName));
                }
            }
        }
        parent.deleteDirectory(Path.of(name));
    }

    /** @return false if something was left out */
    private static boolean list(SecureDirectoryStream<Path> folder, String prefix, List<Entry> entries,
            long[] hashed, int depth) throws IOException {
        boolean complete = true;
        for (Path child : folder) {
            if (entries.size() >= MAX_TREE_ENTRIES) {
                return false;
            }
            String name = child.getFileName().toString();
            try {
                BasicFileAttributes attributes = attributes(folder, name);
                String path = prefix + name;
                if (attributes.isDirectory()) {
                    if (HIDDEN_FOLDERS.contains(name)) {
                        continue;
                    }
                    entries.add(new Entry(path, "directory", 0, null, false));
                    if (depth == MAX_DEPTH) {
                        complete = false;
                        continue;
                    }
                    try (var next = folder.newDirectoryStream(Path.of(name), LinkOption.NOFOLLOW_LINKS)) {
                        complete &= list(next, path + "/", entries, hashed, depth + 1);
                    }
                } else if (attributes.isRegularFile()) {
                    long size = attributes.size();
                    String hash = null;
                    if (size <= MAX_FILE_BYTES && hashed[0] + size <= MAX_TREE_HASHED_BYTES) {
                        hashed[0] += size;
                        hash = sha256(readFile(folder, name, MAX_FILE_BYTES));
                    }
                    entries.add(new Entry(path, "file", size, hash,
                            permissions(folder, name).contains(PosixFilePermission.OWNER_EXECUTE)));
                } else {
                    entries.add(new Entry(path, "other", 0, null, false));
                }
            } catch (FileSystemException | ApiException e) {
                complete = false;   // deleted or changed while we were looking, or not readable
            }
        }
        return complete;
    }

    private static BasicFileAttributes attributes(SecureDirectoryStream<Path> folder, String name)
            throws IOException {
        return folder.getFileAttributeView(Path.of(name), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .readAttributes();
    }

    private static Set<PosixFilePermission> permissions(SecureDirectoryStream<Path> folder, String name)
            throws IOException {
        return folder.getFileAttributeView(Path.of(name), PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .readAttributes().permissions();
    }

    private static boolean exists(SecureDirectoryStream<Path> folder, String name) throws IOException {
        try {
            attributes(folder, name);
            return true;
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    // ---- small helpers

    /** Splits a path from the caller into names, and refuses everything unusual. */
    static List<String> parts(String path) {
        List<String> parts = List.of(path.split("/", -1));
        boolean bad = path.length() > 1024 || parts.size() > MAX_DEPTH || parts.stream().anyMatch(part ->
                part.isEmpty() || part.equals(".") || part.equals("..") || part.length() > 255
                        || part.chars().anyMatch(Character::isISOControl));
        if (bad) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PATH", "Invalid path",
                    "Use a path inside the workspace, such as src/Main.java.");
        }
        return parts;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private ReentrantLock lock(UUID sandbox) {
        ReentrantLock lock = locks.computeIfAbsent(sandbox, id -> new ReentrantLock());
        lock.lock();
        if (isFrozen(sandbox)) {
            lock.unlock();
            throw new ApiException(HttpStatus.CONFLICT, "WORKSPACE_FROZEN", "Workspace frozen",
                    "The final submission was made, so files cannot be changed any more.");
        }
        return lock;
    }

    private static ApiException explain(FileSystemException e) {
        if (e instanceof NoSuchFileException) {
            return new ApiException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "File not found",
                    "There is no file at this path.");
        }
        // A link, a file where a folder is expected, or missing permissions
        return new ApiException(HttpStatus.CONFLICT, "PATH_NOT_USABLE", "Path not usable",
                "Part of this path is a link, is not a folder, or cannot be opened.");
    }

    private static ApiException notAFile() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_A_FILE", "Not a file",
                "Only ordinary files can be opened, not folders or links.");
    }

    private static ApiException tooLarge() {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "File too large",
                "The editor opens files up to 5 MB.");
    }

    private static ApiException changed(String detail) {
        return new ApiException(HttpStatus.PRECONDITION_FAILED, "FILE_CHANGED", "File changed", detail);
    }

    private static void run(String... command) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            process.waitFor();   // the caller checks the result
        } catch (InterruptedException e) {
            process.destroy();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }
}
