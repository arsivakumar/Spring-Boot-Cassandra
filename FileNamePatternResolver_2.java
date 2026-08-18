package com.example.filename;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a configured file-name pattern into a real file name by replacing the
 * date/time tokens with actual values.
 *
 * <pre>
 *   ABCOUTMMddyyyyHHmmss     -&gt; ABCOUT08182026143005
 *   ABCOUTMMddyyHHmmss       -&gt; ABCOUT081826143005
 *   ABCOUTyyyyMMddHHmmss     -&gt; ABCOUT20260818143005
 *   ABCOUTMMddyyyyABSHHmmss  -&gt; ABCOUT08182026ABS143005
 * </pre>
 *
 * Usage:
 * <pre>
 *   String fileName = FileNamePatternResolver.resolve(pattern, LocalDateTime.now());
 * </pre>
 *
 * <p><b>Why a custom resolver?</b> {@code DateTimeFormatter.ofPattern("ABCOUTMMddyyyyHHmmss")}
 * throws {@code Unknown pattern letter: C}, and the {@code S} in {@code ABS} would be read as
 * milliseconds. This class formats only the recognised tokens
 * ({@code yyyy yy MM dd HH hh mm ss SSS}) and copies every other character through as a literal.
 *
 * <p>Java 8 compatible, stateless and thread-safe.
 */
public final class FileNamePatternResolver {

    /** One or more adjacent date/time tokens; longest alternative first (yyyy before yy). */
    private static final Pattern TOKENS =
            Pattern.compile("(?:yyyy|yy|MM|dd|HH|hh|mm|ss|SSS)+");

    /** DateTimeFormatter is immutable - cache one per distinct token run. */
    private static final Map<String, DateTimeFormatter> CACHE = new ConcurrentHashMap<String, DateTimeFormatter>();

    private FileNamePatternResolver() {
        // utility class
    }

    /**
     * Resolves any of the configured patterns.
     *
     * @param pattern configured pattern, e.g. {@code ABCOUTMMddyyyyABSHHmmss}
     * @param when    timestamp to substitute, usually {@code LocalDateTime.now()}
     * @return the concrete file name, e.g. {@code ABCOUT08182026ABS143005};
     *         a null/empty pattern is returned unchanged
     */
    public static String resolve(String pattern, LocalDateTime when) {
        if (pattern == null || pattern.isEmpty()) {
            return pattern;
        }
        if (when == null) {
            throw new IllegalArgumentException("when must not be null");
        }

        Matcher matcher = TOKENS.matcher(pattern);
        StringBuilder out = new StringBuilder(pattern.length() + 8);
        int cursor = 0;
        while (matcher.find()) {
            out.append(pattern, cursor, matcher.start());        // literal, e.g. ABCOUT / ABS
            out.append(formatter(matcher.group()).format(when)); // date/time, e.g. MMddyyyy
            cursor = matcher.end();
        }
        out.append(pattern, cursor, pattern.length());           // trailing literal
        return out.toString();
    }

    private static DateTimeFormatter formatter(String tokens) {
        DateTimeFormatter f = CACHE.get(tokens);
        if (f == null) {
            f = DateTimeFormatter.ofPattern(tokens);
            CACHE.put(tokens, f);
        }
        return f;
    }
}
