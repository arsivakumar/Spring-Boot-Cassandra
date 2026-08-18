package com.example.filename;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves configured file-name patterns such as
 *
 * <pre>
 *   ABCOUTMMddyyyyHHmmss      -&gt; ABCOUT08182026143005
 *   ABCOUTMMddyyHHmmss        -&gt; ABCOUT081826143005
 *   ABCOUTyyyyMMddHHmmss      -&gt; ABCOUT20260818143005
 *   ABCOUTMMddyyyyABSHHmmss   -&gt; ABCOUT08182026ABS143005
 * </pre>
 *
 * into concrete file names by substituting the date/time tokens with real values.
 *
 * <p><b>Why not feed the whole string to {@link DateTimeFormatter} directly?</b><br>
 * Letters like {@code A}, {@code B}, {@code C}, {@code O}, {@code U}, {@code T} and {@code S}
 * are reserved pattern letters in {@code DateTimeFormatter}. Passing
 * {@code "ABCOUTMMddyyyyHHmmss"} straight to {@code DateTimeFormatter.ofPattern(...)} throws
 * {@code IllegalArgumentException} (or silently formats the prefix as era/day-of-year/etc.).
 * This class instead scans the pattern for <i>known</i> date/time tokens, formats only those
 * runs, and copies everything else through verbatim as a literal.
 *
 * <p>Recognised tokens (longest match wins):
 * {@code yyyy, yy, MM, dd, HH, hh, mm, ss, SSS}.
 * A stray letter that is <i>not</i> part of a recognised token (the {@code S} in {@code ABS},
 * the {@code T} in {@code ABCOUT}) is treated as a literal.
 *
 * <p>Thread-safe and immutable; all methods are static.
 */
public final class FileNamePatternResolver {

    /**
     * Recognised date/time tokens. Order matters: longer alternatives first so that
     * {@code yyyy} wins over {@code yy}.
     */
    private static final String TOKEN_ALTERNATION = "yyyy|yy|MM|dd|HH|hh|mm|ss|SSS";

    /** One or more adjacent tokens, e.g. {@code MMddyyyyHHmmss}. */
    private static final Pattern TOKEN_RUN = Pattern.compile("(?:" + TOKEN_ALTERNATION + ")+");

    /** Single token, used when splitting a run into its parts. */
    private static final Pattern SINGLE_TOKEN = Pattern.compile(TOKEN_ALTERNATION);

    /** Formatter cache - {@link DateTimeFormatter} is immutable and thread-safe. */
    private static final Map<String, DateTimeFormatter> FORMATTER_CACHE = new ConcurrentHashMap<>();

    private FileNamePatternResolver() {
        // utility class
    }

    // ------------------------------------------------------------------
    // Formatting: pattern -> actual file name
    // ------------------------------------------------------------------

    /** Resolves the pattern using the current date/time. */
    public static String resolve(String pattern) {
        return resolve(pattern, LocalDateTime.now());
    }

    /**
     * Resolves the pattern using the supplied date/time.
     *
     * @param pattern configured file-name pattern, e.g. {@code ABCOUTMMddyyyyHHmmss}
     * @param when    the timestamp to substitute
     * @return the concrete file name, e.g. {@code ABCOUT08182026143005}
     */
    public static String resolve(String pattern, LocalDateTime when) {
        if (pattern == null || pattern.isEmpty()) {
            return pattern;
        }
        if (when == null) {
            throw new IllegalArgumentException("when must not be null");
        }

        Matcher matcher = TOKEN_RUN.matcher(pattern);
        StringBuilder out = new StringBuilder(pattern.length() + 8);
        int cursor = 0;
        while (matcher.find()) {
            out.append(pattern, cursor, matcher.start());          // literal part
            out.append(formatter(matcher.group()).format(when));   // date/time part
            cursor = matcher.end();
        }
        out.append(pattern, cursor, pattern.length());
        return out.toString();
    }

    /**
     * Convenience overload that appends an extension.
     *
     * @param extension e.g. {@code "txt"} or {@code ".txt"}; ignored when null/blank
     */
    public static String resolve(String pattern, LocalDateTime when, String extension) {
        String base = resolve(pattern, when);
        if (extension == null || extension.trim().isEmpty()) {
            return base;
        }
        return extension.startsWith(".") ? base + extension : base + "." + extension;
    }

    /**
     * Legacy overload for code that still carries a {@link java.util.Date}.
     * Uses the JVM default time zone.
     */
    public static String resolve(String pattern, java.util.Date when) {
        if (when == null) {
            throw new IllegalArgumentException("when must not be null");
        }
        LocalDateTime ldt = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(when.getTime()), java.time.ZoneId.systemDefault());
        return resolve(pattern, ldt);
    }

    // ------------------------------------------------------------------
    // Introspection helpers
    // ------------------------------------------------------------------

    /** Returns the date/time runs found in the pattern, e.g. {@code [MMddyyyy, HHmmss]}. */
    public static List<String> dateTimeTokens(String pattern) {
        List<String> tokens = new ArrayList<>();
        if (pattern == null) {
            return tokens;
        }
        Matcher matcher = TOKEN_RUN.matcher(pattern);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }

    /** {@code true} when the pattern contains at least one date/time token. */
    public static boolean hasDateTimeToken(String pattern) {
        return pattern != null && TOKEN_RUN.matcher(pattern).find();
    }

    /**
     * Converts the pattern into an equivalent, fully quoted {@link DateTimeFormatter} pattern -
     * literals wrapped in single quotes - so it can be handed to a formatter directly.
     *
     * <pre>
     *   ABCOUTMMddyyyyABSHHmmss  -&gt;  'ABCOUT'MMddyyyy'ABS'HHmmss
     * </pre>
     *
     * Useful when an existing API demands a {@code DateTimeFormatter} rather than a String.
     */
    public static String toQuotedFormatterPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return pattern;
        }
        Matcher matcher = TOKEN_RUN.matcher(pattern);
        StringBuilder out = new StringBuilder(pattern.length() + 8);
        int cursor = 0;
        while (matcher.find()) {
            appendQuotedLiteral(out, pattern.substring(cursor, matcher.start()));
            out.append(matcher.group());
            cursor = matcher.end();
        }
        appendQuotedLiteral(out, pattern.substring(cursor));
        return out.toString();
    }

    /** Builds a {@link DateTimeFormatter} for the whole pattern (literals auto-quoted). */
    public static DateTimeFormatter toFormatter(String pattern) {
        return DateTimeFormatter.ofPattern(toQuotedFormatterPattern(pattern));
    }

    /**
     * Builds a regex that matches file names produced from this pattern -
     * handy for scanning a directory.
     *
     * <pre>
     *   ABCOUTMMddyyyyHHmmss  -&gt;  \QABCOUT\E\d{14}
     * </pre>
     */
    public static Pattern toFileNameRegex(String pattern) {
        StringBuilder regex = new StringBuilder();
        Matcher matcher = TOKEN_RUN.matcher(pattern);
        int cursor = 0;
        while (matcher.find()) {
            appendQuotedRegex(regex, pattern.substring(cursor, matcher.start()));
            regex.append("\\d{").append(matcher.group().length()).append('}');
            cursor = matcher.end();
        }
        appendQuotedRegex(regex, pattern.substring(cursor));
        return Pattern.compile(regex.toString());
    }

    // ------------------------------------------------------------------
    // Parsing: actual file name -> LocalDateTime  (reverse direction)
    // ------------------------------------------------------------------

    /**
     * Extracts the timestamp back out of a concrete file name.
     *
     * @param fileName e.g. {@code ABCOUT08182026ABS143005}
     * @param pattern  e.g. {@code ABCOUTMMddyyyyABSHHmmss}
     * @return the parsed timestamp; fields absent from the pattern default to
     *         year 2000 / January / 1st / 00:00:00
     * @throws IllegalArgumentException if the file name does not match the pattern
     */
    public static LocalDateTime parse(String fileName, String pattern) {
        if (fileName == null || pattern == null) {
            throw new IllegalArgumentException("fileName and pattern must not be null");
        }

        StringBuilder regex = new StringBuilder();
        StringBuilder combinedTokens = new StringBuilder();
        Matcher matcher = TOKEN_RUN.matcher(pattern);
        int cursor = 0;
        while (matcher.find()) {
            appendQuotedRegex(regex, pattern.substring(cursor, matcher.start()));
            regex.append("(\\d{").append(matcher.group().length()).append("})");
            combinedTokens.append(matcher.group());
            cursor = matcher.end();
        }
        appendQuotedRegex(regex, pattern.substring(cursor));

        Matcher fileMatcher = Pattern.compile(regex.toString()).matcher(fileName);
        if (!fileMatcher.matches()) {
            throw new IllegalArgumentException(
                    "File name '" + fileName + "' does not match pattern '" + pattern + "'");
        }
        if (combinedTokens.length() == 0) {
            throw new IllegalArgumentException("Pattern '" + pattern + "' has no date/time token");
        }

        StringBuilder value = new StringBuilder();
        for (int i = 1; i <= fileMatcher.groupCount(); i++) {
            value.append(fileMatcher.group(i));
        }
        return LocalDateTime.parse(value.toString(), lenientParser(combinedTokens.toString()));
    }

    // ------------------------------------------------------------------
    // internals
    // ------------------------------------------------------------------

    private static DateTimeFormatter formatter(String tokenRun) {
        return FORMATTER_CACHE.computeIfAbsent(tokenRun, DateTimeFormatter::ofPattern);
    }

    /** Parser that supplies defaults for any field the pattern does not carry. */
    private static DateTimeFormatter lenientParser(String tokens) {
        DateTimeFormatterBuilder b = new DateTimeFormatterBuilder().appendPattern(tokens);
        if (tokens.indexOf('y') < 0) {
            b.parseDefaulting(ChronoField.YEAR, 2000);
        }
        if (tokens.indexOf('M') < 0) {
            b.parseDefaulting(ChronoField.MONTH_OF_YEAR, 1);
        }
        if (tokens.indexOf('d') < 0) {
            b.parseDefaulting(ChronoField.DAY_OF_MONTH, 1);
        }
        if (tokens.indexOf('H') < 0 && tokens.indexOf('h') < 0) {
            b.parseDefaulting(ChronoField.HOUR_OF_DAY, 0);
        }
        if (tokens.indexOf('m') < 0) {
            b.parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0);
        }
        if (tokens.indexOf('s') < 0) {
            b.parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0);
        }
        return b.toFormatter();
    }

    private static void appendQuotedLiteral(StringBuilder out, String literal) {
        if (literal.isEmpty()) {
            return;
        }
        // a single quote inside a literal is escaped by doubling it
        out.append('\'').append(literal.replace("'", "''")).append('\'');
    }

    private static void appendQuotedRegex(StringBuilder out, String literal) {
        if (!literal.isEmpty()) {
            out.append(Pattern.quote(literal));
        }
    }

    /** Splits a token run into its individual tokens - used by the demo output only. */
    public static List<String> splitTokens(String tokenRun) {
        List<String> parts = new ArrayList<>();
        Matcher m = SINGLE_TOKEN.matcher(tokenRun);
        while (m.find()) {
            parts.add(m.group());
        }
        return parts;
    }
}
