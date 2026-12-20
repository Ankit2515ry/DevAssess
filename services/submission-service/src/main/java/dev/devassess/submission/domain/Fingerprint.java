package dev.devassess.submission.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds similar code with "winnowing", the method of the tool MOSS (design 06 §12). Renaming
 * variables and changing spaces or comments does not help:
 *
 * <ol>
 * <li>the code becomes words, where every name is the same word;
 * <li>each group of K words in a row gets a number (a hash);
 * <li>of each WINDOW of numbers, only the smallest one is kept. So there are few numbers, but any
 *     common part of at least K + WINDOW - 1 words is found for sure.
 * </ol>
 */
public final class Fingerprint {

    private static final int K = 10;
    private static final int WINDOW = 6;
    /** With less code than this, two honest solutions look the same. */
    public static final int MIN_HASHES = 15;

    /** Simple on purpose: without nested repetitions, no text of a candidate can make it slow. */
    private static final Pattern WORDS = Pattern.compile("(?<comment>/\\*.*?\\*/|//[^\\n]*+|#[^\\n]*+)"
            + "|(?<string>\"[^\"\\n]*+\"|'[^'\\n]*+')|(?<number>\\d[\\w.]*+)|(?<name>[\\p{L}_$][\\w$]*+)"
            + "|(?<sign>[^\\s\\w])", Pattern.DOTALL);
    private static final Set<String> KEYWORDS = Set.of("if", "else", "elif", "for", "while", "do", "switch", "case",
            "return", "throw", "raise", "try", "catch", "except", "finally", "new", "class", "record", "interface",
            "def", "function", "async", "await", "yield", "lambda", "break", "continue", "import", "from", "in", "is",
            "not", "and", "or", "null", "None", "true", "false", "True", "False", "const", "let", "var", "this", "self",
            "static", "final", "public", "private", "with", "synchronized");

    private Fingerprint() {
    }

    /** Of the changed files, without what was already in the starter. */
    public static Set<Long> of(List<CodeChange> changes) {
        Set<Long> all = new TreeSet<>();
        for (CodeChange change : changes) {
            if (change.after() != null && !change.binary()) {
                Set<Long> hashes = of(change.after());
                if (change.before() != null) {
                    hashes.removeAll(everyHash(change.before()));
                }
                all.addAll(hashes);
            }
        }
        return all;
    }

    static Set<Long> of(String code) {
        List<Long> hashes = hashes(code);
        Set<Long> kept = new TreeSet<>();
        for (int i = 0; i + WINDOW <= hashes.size(); i++) {
            kept.add(hashes.subList(i, i + WINDOW).stream().min(Long::compare).orElseThrow());
        }
        return kept;
    }

    private static Set<Long> everyHash(String code) {
        return new TreeSet<>(hashes(code));
    }

    private static List<Long> hashes(String code) {
        List<String> words = words(code);
        List<Long> hashes = new ArrayList<>();
        for (int i = 0; i + K <= words.size(); i++) {
            long hash = 1125899906842597L;
            for (String word : words.subList(i, i + K)) {
                for (int c = 0; c < word.length(); c++) {
                    hash = 31 * hash + word.charAt(c);
                }
                hash = 31 * hash + ' ';
            }
            hashes.add(mix(hash));
        }
        return hashes;
    }

    /** Spreads the numbers, so that "the smallest" is a random choice and not always the same words. */
    private static long mix(long hash) {
        hash = (hash ^ hash >>> 30) * 0xbf58476d1ce4e5b9L;
        hash = (hash ^ hash >>> 27) * 0x94d049bb133111ebL;
        return hash ^ hash >>> 31;
    }

    private static List<String> words(String code) {
        List<String> words = new ArrayList<>();
        Matcher matcher = WORDS.matcher(code);
        while (matcher.find()) {
            if (matcher.group("string") != null) {
                words.add("S");
            } else if (matcher.group("number") != null) {
                words.add("0");
            } else if (matcher.group("name") != null) {
                words.add(KEYWORDS.contains(matcher.group()) ? matcher.group() : "N");
            } else if (matcher.group("sign") != null) {
                words.add(matcher.group());
            }
        }
        return words;
    }

    /** @return which part of the smaller one is also in the other, from 0 to 100; 0 if there is too little code */
    public static int similarity(Set<Long> a, Set<Long> b) {
        Set<Long> small = a.size() <= b.size() ? a : b;
        Set<Long> large = small == a ? b : a;
        if (small.size() < MIN_HASHES) {
            return 0;
        }
        return (int) (100 * small.stream().filter(large::contains).count() / small.size());
    }
}
