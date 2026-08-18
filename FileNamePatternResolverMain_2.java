package com.example.filename;

import java.time.LocalDateTime;

/**
 * Runnable demo / self-test for {@link FileNamePatternResolver} - plain Java 8, no JUnit needed.
 *
 * <pre>
 *   javac -d out src/com/example/filename/*.java
 *   java  -cp out com.example.filename.FileNamePatternResolverMain
 * </pre>
 */
public class FileNamePatternResolverMain {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {

        // Fixed timestamp so expected values are deterministic: 18 Aug 2026, 14:30:05.123
        LocalDateTime ts = LocalDateTime.of(2026, 8, 18, 14, 30, 5, 123000000);

        System.out.println("Timestamp used: " + ts);

        // --- 1. The four configured patterns ---------------------------------
        System.out.println("\n--- 1. Configured patterns ---");
        check("ABCOUTMMddyyyyHHmmss",    ts, "ABCOUT08182026143005");
        check("ABCOUTMMddyyHHmmss",      ts, "ABCOUT081826143005");
        check("ABCOUTyyyyMMddHHmmss",    ts, "ABCOUT20260818143005");
        check("ABCOUTMMddyyyyABSHHmmss", ts, "ABCOUT08182026ABS143005");

        // --- 2. Other pattern shapes -----------------------------------------
        System.out.println("\n--- 2. Other shapes ---");
        check("ABCOUT_yyyyMMdd_HHmmss",  ts, "ABCOUT_20260818_143005"); // separators
        check("yyyyMMddHHmmss",          ts, "20260818143005");         // no prefix
        check("ABCOUTyyyyMMdd",          ts, "ABCOUT20260818");         // date only
        check("ABCOUTHHmmss",            ts, "ABCOUT143005");           // time only
        check("ABCOUTyyyyMMddHHmmssSSS", ts, "ABCOUT20260818143005123");// with millis
        check("ABCOUTMMddyyyyhhmmss",    ts, "ABCOUT08182026023005");   // 12-hour clock
        check("ABCOUTddMMyyyy",          ts, "ABCOUT18082026");         // reordered tokens
        check("ABCOUTyyyyMMddENDHHmmss", ts, "ABCOUT20260818END143005");// literal in middle
        check("ABCOUTMMddyyyyHHmmss.txt", ts, "ABCOUT08182026143005.txt"); // with extension
        check("ABCOUT",                  ts, "ABCOUT");                 // no token at all

        // --- 3. Edge cases ----------------------------------------------------
        System.out.println("\n--- 3. Edge cases ---");
        checkEq("null pattern", String.valueOf(FileNamePatternResolver.resolve(null, ts)), "null");
        checkEq("empty pattern", FileNamePatternResolver.resolve("", ts), "");
        checkTrue("'ABS' stays literal (S is a formatter letter)",
                FileNamePatternResolver.resolve("ABCOUTMMddyyyyABSHHmmss", ts).contains("ABS"));
        boolean threw = false;
        try {
            FileNamePatternResolver.resolve("ABCOUTyyyyMMdd", null);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        checkTrue("null timestamp throws IllegalArgumentException", threw);

        // Same pattern, different timestamp -> different name (no stale caching)
        checkEq("different timestamp",
                FileNamePatternResolver.resolve("ABCOUTMMddyyyyHHmmss",
                        LocalDateTime.of(2027, 1, 2, 3, 4, 5)),
                "ABCOUT01022027030405");

        // --- 3b. Quoted literals and zone / offset tokens ---------------------
        System.out.println("\n--- 3b. Quoted literals + zone tokens ---");
        java.time.ZonedDateTime zdt = ts.atZone(java.time.ZoneId.of("Europe/Rome"));

        checkEq("yyyyMMdd'T'HHmmssSSSz",
                FileNamePatternResolver.resolve("yyyyMMdd'T'HHmmssSSSz", zdt),
                "20260818T143005123CEST");
        checkEq("yyyyMMdd'T'HHmmssSSS (no zone token, LocalDateTime ok)",
                FileNamePatternResolver.resolve("yyyyMMdd'T'HHmmssSSS", ts),
                "20260818T143005123");
        checkEq("ABCOUTyyyyMMdd'T'HHmmssXXX",
                FileNamePatternResolver.resolve("ABCOUTyyyyMMdd'T'HHmmssXXX", zdt),
                "ABCOUT20260818T143005+02:00");
        checkEq("quoted literal that collides with a token: 'MAX'yyyyMMdd",
                FileNamePatternResolver.resolve("'MAX'yyyyMMdd", ts),
                "MAX20260818");

        // our output must equal the JDK formatter for patterns that are already legal
        String legal = "yyyyMMdd'T'HHmmssSSSz";
        checkEq("matches DateTimeFormatter for a legal pattern",
                FileNamePatternResolver.resolve(legal, zdt),
                java.time.format.DateTimeFormatter.ofPattern(legal).format(zdt));

        // zone token + LocalDateTime -> clear error instead of a silent 'z' in the name
        boolean zoneThrew = false;
        try {
            FileNamePatternResolver.resolve("yyyyMMdd'T'HHmmssSSSz", ts);
        } catch (IllegalArgumentException e) {
            zoneThrew = true;
            System.out.println("  (expected) " + e.getMessage());
        }
        checkTrue("zone token with LocalDateTime throws a clear error", zoneThrew);

        // --- 4. Why the naive call does not work ------------------------------
        System.out.println("\n--- 4. Why not DateTimeFormatter.ofPattern directly? ---");
        try {
            java.time.format.DateTimeFormatter.ofPattern("ABCOUTMMddyyyyHHmmss").format(ts);
            System.out.println("  naive call unexpectedly succeeded");
        } catch (RuntimeException e) {
            System.out.println("  naive call fails: " + e.getClass().getSimpleName()
                    + " - " + e.getMessage());
        }

        // --- 5. Real production usage (current time) --------------------------
        System.out.println("\n--- 5. Using the current time ---");
        String[] configured = {
                "ABCOUTMMddyyyyHHmmss",
                "ABCOUTMMddyyHHmmss",
                "ABCOUTyyyyMMddHHmmss",
                "ABCOUTMMddyyyyABSHHmmss"
        };
        for (int i = 0; i < configured.length; i++) {
            System.out.printf("  %-26s -> %s%n", configured[i],
                    FileNamePatternResolver.resolve(configured[i], LocalDateTime.now()));
        }

        System.out.println("\nPASSED: " + passed + "   FAILED: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---------------- tiny assert helpers ----------------

    private static void check(String pattern, LocalDateTime ts, String expected) {
        checkEq(pattern, FileNamePatternResolver.resolve(pattern, ts), expected);
    }

    private static void checkEq(String label, String actual, String expected) {
        if (expected.equals(actual)) {
            passed++;
            System.out.printf("  [PASS] %-30s -> %s%n", label, actual);
        } else {
            failed++;
            System.out.printf("  [FAIL] %-30s expected=%s actual=%s%n", label, expected, actual);
        }
    }

    private static void checkTrue(String label, boolean condition) {
        if (condition) {
            passed++;
            System.out.printf("  [PASS] %s%n", label);
        } else {
            failed++;
            System.out.printf("  [FAIL] %s%n", label);
        }
    }
}
