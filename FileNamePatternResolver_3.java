package com.example.filename;

import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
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
 *   yyyyMMdd'T'HHmmssSSSz    -&gt; 20260818T143005123CEST   (needs a zoned value)
 * </pre>
 *
 * Usage:
 * <pre>
 *   String name = FileNamePatternResolver.resolve(pattern, LocalDateTime.now());
 *   // patterns containing z / Z / X / VV need a zone-aware value:
 *   String name = FileNamePatternResolver.resolve(pattern, ZonedDateTime.now());
 * </pre>
 *
 * <p><b>Why a custom resolver?</b> {@code DateTimeFormatter.ofPattern("ABCOUTMMddyyyyHHmmss")}
 * throws {@code Unknown pattern letter: C}, and the {@code S} in {@code ABS} would be read as
 * milliseconds. This class formats only the recognised tokens and copies every other character
 * through as a literal.
 *
 * <p>Recognised tokens (longest match wins):
 * <pre>
 *   date/time : yyyy yy MMMM MMM MM dd HH hh mm ss SSS
 *   zone      : zzzz z VV XXX XX X Z
 * </pre>
 * Anything else is a literal. Standard {@link DateTimeFormatter} single-quote escaping is
 * honoured, so {@code 'T'} emits {@code T} and {@code ''} emits a single quote - quote any
 * literal that would otherwise collide with a token (e.g. {@code 'MAX'yyyyMMdd}).
 *
 * <p>Java 8 compatible, stateless and thread-safe.
 */
public final class FileNamePatternResolver {

    /**
     * Either a quoted literal (group 1 = its content) or a run of one or more date/time
     * tokens (group 2). Longest alternative first: yyyy before yy, XXX before XX before X.
     */
    private static final Pattern PARTS = Pattern.compile(
            "'([^']*(?:''[^']*)*)'"
          + "|((?:yyyy|yy|MMMM|MMM|MM|dd|HH|hh|mm|ss|SSS|zzzz|z|VV|XXX|XX|X|Z)+)");

    /** DateTimeFormatter is immutable - cache one per distinct token run. */
    private static final Map<String, DateTimeFormatter> CACHE =
            new ConcurrentHashMap<String, DateTimeFormatter>();

    private FileNamePatternResolver() {
        // utility class
    }

    /**
     * Resolves any of the configured patterns.
     *
     * @param pattern configured pattern, e.g. {@code ABCOUTMMddyyyyABSHHmmss}
     *                or {@code yyyyMMdd'T'HHmmssSSSz}
     * @param when    the value to substitute - a {@code LocalDateTime}, or a
     *                {@code ZonedDateTime}/{@code OffsetDateTime} when the pattern
     *                contains zone or offset tokens
     * @return the concrete file name; a null/empty pattern is returned unchanged
     * @throws IllegalArgumentException if {@code when} is null, or if it cannot supply a
     *                                  field the pattern asks for (e.g. {@code z} with a
     *                                  {@code LocalDateTime})
     */
    public static String resolve(String pattern, TemporalAccessor when) {
        if (pattern == null || pattern.isEmpty()) {
            return pattern;
        }
        if (when == null) {
            throw new IllegalArgumentException("when must not be null");
        }

        Matcher matcher = PARTS.matcher(pattern);
        StringBuilder out = new StringBuilder(pattern.length() + 8);
        int cursor = 0;
        while (matcher.find()) {
            out.append(pattern, cursor, matcher.start());   // plain literal, e.g. ABCOUT / ABS
            if (matcher.group(1) != null) {                 // quoted literal, e.g. 'T'
                String literal = matcher.group(1);
                out.append(literal.isEmpty() ? "'" : literal.replace("''", "'"));
            } else {                                        // token run, e.g. MMddyyyy
                out.append(format(matcher.group(2), when, pattern));
            }
            cursor = matcher.end();
        }
        out.append(pattern, cursor, pattern.length());       // trailing literal
        return out.toString();
    }

    private static String format(String tokens, TemporalAccessor when, String pattern) {
        DateTimeFormatter formatter = CACHE.get(tokens);
        if (formatter == null) {
            formatter = DateTimeFormatter.ofPattern(tokens);
            CACHE.put(tokens, formatter);
        }
        try {
            return formatter.format(when);
        } catch (java.time.DateTimeException e) {
            throw new IllegalArgumentException("Cannot apply pattern '" + pattern + "': token '"
                    + tokens + "' is not supported by " + when.getClass().getSimpleName()
                    + " (" + when + "). Use a ZonedDateTime/OffsetDateTime for zone or offset"
                    + " tokens.", e);
        }
    }
}
