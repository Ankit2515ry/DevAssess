package dev.devassess.grading.model;

import java.util.Collection;
import java.util.regex.Pattern;

/** Patterns for file paths and test ids. frontend/src/ide/files.ts has the same rules for the padlocks. */
public final class Patterns {

    private Patterns() {
    }

    /** ** means any folders, also none; * means anything inside one name. */
    public static boolean path(String pattern, String path) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (pattern.startsWith("**/", i)) {
                regex.append("(?:.*/)?");
                i += 2;
            } else if (pattern.startsWith("**", i)) {
                regex.append(".*");
                i++;
            } else if (c == '*') {
                regex.append("[^/]*");
            } else if (c == '?') {
                regex.append("[^/]");
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(regex.toString(), Pattern.DOTALL).matcher(path).matches();
    }

    public static boolean anyPath(Collection<String> patterns, String path) {
        return patterns.stream().anyMatch(pattern -> path(pattern, path));
    }

    /** For test ids: * means anything. */
    public static boolean testId(String pattern, String id) {
        String regex = java.util.Arrays.stream(pattern.split("\\*", -1)).map(Pattern::quote)
                .collect(java.util.stream.Collectors.joining(".*"));
        return Pattern.compile(regex, Pattern.DOTALL).matcher(id).matches();
    }
}
