package dev.devassess.agent;

import com.github.luben.zstd.ZstdInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.UUID;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

/** Unpacks a .tar.zst archive into a workspace. Accepts only ordinary files and folders. */
final class StarterArchive {

    static final int MAX_BYTES = 50 * 1024 * 1024;
    private static final int MAX_ENTRIES = 5000;

    private StarterArchive() {
    }

    /** @return one file of the archive, or null */
    static byte[] read(byte[] archive, String path) throws IOException {
        try (var tar = new TarArchiveInputStream(new ZstdInputStream(new ByteArrayInputStream(archive)))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (entry.isFile() && entry.getName().replaceFirst("^\\./", "").equals(path)) {
                    return tar.readNBytes(WorkspaceFiles.MAX_FILE_BYTES);
                }
            }
        }
        return null;
    }

    static void unpack(byte[] archive, UUID sandbox, WorkspaceFiles files) throws IOException {
        try (var tar = new TarArchiveInputStream(new ZstdInputStream(new ByteArrayInputStream(archive)))) {
            long total = 0;
            int count = 0;
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                String path = entry.getName().replaceFirst("^\\./", "").replaceFirst("/$", "");
                if (path.isEmpty() || path.equals(".")) {
                    continue;   // the top folder
                }
                if (++count > MAX_ENTRIES) {
                    throw new IOException("Too many files in the archive");
                }
                if (entry.isDirectory()) {
                    files.createFolder(sandbox, path);
                } else if (entry.isFile() && !entry.isSymbolicLink() && !entry.isLink()) {
                    // Do not trust the size in the header: a small archive can unpack to gigabytes
                    byte[] bytes = tar.readNBytes((int) (MAX_BYTES - total + 1));
                    total += bytes.length;
                    if (total > MAX_BYTES) {
                        throw new IOException("The archive is too large");
                    }
                    files.put(sandbox, path, bytes, (entry.getMode() & 0100) != 0);
                } else {
                    throw new IOException("Not an ordinary file: " + path);
                }
            }
        }
    }
}
