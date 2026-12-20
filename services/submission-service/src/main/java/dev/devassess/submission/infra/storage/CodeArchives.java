package dev.devassess.submission.infra.storage;

import com.github.luben.zstd.ZstdInputStream;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.submission.domain.CodeChange;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Reads submitted code to show it to a reviewer. Candidates made these archives, so nothing is
 * written to the disk and nothing is executed; links are skipped, and the sizes are limited.
 */
@Component
public class CodeArchives {

    private static final int MAX_FILES = 5000;
    private static final int MAX_FILE_BYTES = 300_000;
    private static final long MAX_BYTES = 50L * 1024 * 1024;
    private static final byte[] TOO_LARGE = {0};   // shown like a file that is not text

    private final S3Client s3;
    private final StorageProperties storage;

    CodeArchives(S3Client s3, StorageProperties storage) {
        this.s3 = s3;
        this.storage = storage;
    }

    /** What the candidate changed, compared with the starter files. */
    public List<CodeChange> changes(GradingJobRequestedV1 job) throws IOException {
        Map<String, byte[]> before = read(storage.contentBucket(), job.starter().key());
        Map<String, byte[]> after = read(storage.workspacesBucket(), job.archive().key());
        var paths = new TreeSet<>(before.keySet());
        paths.addAll(after.keySet());
        List<CodeChange> changes = new ArrayList<>();
        for (String path : paths) {
            byte[] old = before.get(path);
            byte[] now = after.get(path);
            if (!Arrays.equals(old, now)) {
                changes.add(new CodeChange(path, old == null ? CodeChange.Kind.NEW
                        : now == null ? CodeChange.Kind.DELETED : CodeChange.Kind.MODIFIED, text(old), text(now),
                        old != null && text(old) == null || now != null && text(now) == null));
            }
        }
        return changes;
    }

    private Map<String, byte[]> read(String bucket, String key) throws IOException {
        try (InputStream in = s3.getObject(request -> request.bucket(bucket).key(key))) {
            return read(in);
        }
    }

    static Map<String, byte[]> read(InputStream archive) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        long total = 0;
        int count = 0;
        try (var tar = new TarArchiveInputStream(new ZstdInputStream(new BufferedInputStream(archive)))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (++count > MAX_FILES) {
                    throw new IOException("The archive has too many files");
                }
                boolean ordinary = entry.getLinkFlag() == TarConstants.LF_NORMAL
                        || entry.getLinkFlag() == TarConstants.LF_OLDNORM;
                if (!ordinary || entry.isDirectory()) {
                    continue;
                }
                byte[] bytes = tar.readNBytes(MAX_FILE_BYTES + 1);   // the size in the header may be a lie
                total += bytes.length;
                if (total > MAX_BYTES) {
                    throw new IOException("The archive is too large");
                }
                files.put(entry.getName().replaceFirst("^\\./", ""),
                        bytes.length > MAX_FILE_BYTES ? TOO_LARGE : bytes);
            }
        }
        return files;
    }

    /** @return null if it is not text */
    private static String text(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        for (byte b : bytes) {
            if (b == 0) {
                return null;
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }
}
