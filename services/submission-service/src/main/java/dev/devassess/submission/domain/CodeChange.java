package dev.devassess.submission.domain;

/**
 * @param before null for a new file
 * @param after null for a deleted file
 * @param binary at least one side is not text, or too large to show
 */
public record CodeChange(String path, Kind change, String before, String after, boolean binary) {

    public enum Kind {
        NEW, MODIFIED, DELETED
    }
}
