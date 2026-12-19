package dev.devassess.agent;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Tells the open streams of a sandbox which files changed, for example after "git checkout" in the
 * terminal (design 03 §8.4). It runs only while somebody is connected.
 *
 * <p>The operating system only says that something happened. What happened is then found by
 * comparing two file trees, and those come from the safe walk of {@link WorkspaceFiles}. So a link
 * to a folder of this computer can cause a useless look, but never shows a name from outside.
 */
@Component
class WorkspaceWatcher {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceWatcher.class);
    private static final int DEBOUNCE_MS = 200;
    private static final int MAX_FOLDERS = 2000;
    private static final int MAX_PATHS = 200;

    private final Set<UUID> active = ConcurrentHashMap.newKeySet();
    private final WorkspaceFiles files;
    private final StreamHub hub;

    WorkspaceWatcher(WorkspaceFiles files, StreamHub hub) {
        this.files = files;
        this.hub = hub;
    }

    void watch(UUID sandbox) {
        if (active.add(sandbox)) {
            Thread.ofVirtual().name("files-" + sandbox).start(() -> run(sandbox));
        }
    }

    private void run(UUID sandbox) {
        try (WatchService service = FileSystems.getDefault().newWatchService()) {
            Map<String, WatchKey> folders = new HashMap<>();
            Map<String, String> before = look(sandbox, service, folders);
            while (hub.hasStreams(sandbox)) {
                WatchKey key = service.poll(2, TimeUnit.SECONDS);
                if (key == null) {
                    continue;
                }
                drain(service, key);
                Map<String, String> now = look(sandbox, service, folders);
                report(sandbox, before, now);
                before = now;
            }
        } catch (InterruptedException | ClosedWatchServiceException e) {
            // stopping
        } catch (Exception e) {
            log.warn("No more file changes for sandbox {}: {}", sandbox, e.toString());
        } finally {
            active.remove(sandbox);
            if (hub.hasStreams(sandbox) && !Thread.currentThread().isInterrupted()
                    && java.nio.file.Files.isDirectory(files.root(sandbox))) {
                // Somebody connected just now, or an error happened while somebody was connected
                pause(1000);
                watch(sandbox);
            }
        }
    }

    /** Collects what happens within a short time, so that a build does not cause a thousand looks. */
    private static void drain(WatchService service, WatchKey first) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        for (WatchKey key = first; key != null && System.nanoTime() < end;
                key = service.poll(DEBOUNCE_MS, TimeUnit.MILLISECONDS)) {
            key.pollEvents();
            key.reset();
        }
    }

    /** @return the hash of every file; folders have the text "directory" */
    private Map<String, String> look(UUID sandbox, WatchService service, Map<String, WatchKey> folders)
            throws IOException {
        while (true) {
            Map<String, String> found = new HashMap<>();
            Set<String> present = new HashSet<>(Set.of(""));
            for (WorkspaceFiles.Entry entry : files.tree(sandbox).entries()) {
                boolean folder = entry.type().equals("directory");
                if (folder) {
                    present.add(entry.path());
                }
                found.put(entry.path(), folder ? "directory"
                        : entry.sha256() == null ? entry.type() + entry.size() : entry.sha256());
            }
            folders.entrySet().removeIf(known -> {
                boolean gone = !present.contains(known.getKey()) || !known.getValue().isValid();
                if (gone) {
                    known.getValue().cancel();
                }
                return gone;
            });
            boolean added = false;
            for (String path : present) {
                if (!folders.containsKey(path) && folders.size() < MAX_FOLDERS) {
                    Path folder = files.root(sandbox).resolve(path);
                    try {
                        folders.put(path, folder.register(service, StandardWatchEventKinds.ENTRY_CREATE,
                                StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE));
                        added = true;
                    } catch (IOException e) {
                        // deleted meanwhile
                    }
                }
            }
            if (!added) {
                return found;
            }
            // Look again: files may have been created in a new folder before we watched it
        }
    }

    private void report(UUID sandbox, Map<String, String> before, Map<String, String> now) {
        Set<String> all = new TreeSet<>(before.keySet());
        all.addAll(now.keySet());
        List<String> paths = new ArrayList<>();
        Map<String, String> hashes = new HashMap<>();
        for (String path : all) {
            String hash = now.get(path);
            if (!Objects.equals(before.get(path), hash) && paths.size() < MAX_PATHS) {
                paths.add(path);
                if (hash != null && hash.length() == 64) {
                    hashes.put(path, hash);
                }
            }
        }
        if (!paths.isEmpty()) {
            hub.send(sandbox, Map.of("type", "files.changed", "paths", paths, "hashes", hashes));
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
