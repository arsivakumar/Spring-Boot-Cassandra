package com.example.filename;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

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

        // A fixed timestamp so the expected values are deterministic:
        // 18 Aug 2026, 14:30:05.123
        LocalDateTime ts = LocalDateTime.of(2026, 8, 18, 14, 30, 5, 123_000_000);

        System.out.println("=========================================================");
        System.out.println(" Timestamp used : " + ts);
        System.out.println("=========================================================\n");

        // -------------------------------------------------------------
        // 1. The four configured patterns
        // -------------------------------------------------------------
        System.out.println("--- 1. Configured patterns ------------------------------");
        String[] configured = {
                "ABCOUTMMddyyyyHHmmss",
                "ABCOUTMMddyyHHmmss",
                "ABCOUTyyyyMMddHHmmss",
                "ABCOUTMMddyyyyABSHHmmss"
        };
        for (String p : configured) {
            System.out.printf("%-26s -> %-26s tokens=%s%n",
                    p, FileNamePatternResolver.resolve(p, ts),
                    FileNamePatternResolver.dateTimeTokens(p));
        }
        System.out.println();

        check("ABCOUTMMddyyyyHHmmss",    ts, "ABCOUT08182026143005");
        check("ABCOUTMMddyyHHmmss",      ts, "ABCOUT081826143005");
        check("ABCOUTyyyyMMddHHmmss",    ts, "ABCOUT20260818143005");
        check("ABCOUTMMddyyyyABSHHmmss", ts, "ABCOUT08182026ABS143005");

        // -------------------------------------------------------------
        // 2. More pattern shapes
        // -------------------------------------------------------------
        System.out.println("\n--- 2. Other shapes -------------------------------------");
        check("ABCOUT_yyyyMMdd_HHmmss",   ts, "ABCOUT_20260818_143005"); // separators
        check("yyyyMMddHHmmss",           ts, "20260818143005");         // no prefix
        check("ABCOUTyyyyMMdd",           ts, "ABCOUT20260818");         // date only
        check("ABCOUTHHmmss",             ts, "ABCOUT143005");           // time only
        check("ABCOUTyyyyMMddHHmmssSSS",  ts, "ABCOUT20260818143005123");// millis
        check("ABCOUTMMddyyyyhhmmss",     ts, "ABCOUT08182026023005");   // 12-hour clock
        check("ABCOUT",                   ts, "ABCOUT");                 // no token at all
        check("ABCOUTyyyyMMddENDHHmmss",  ts, "ABCOUT20260818END143005");// literal in middle
        check("ABCOUTddMMyyyy",           ts, "ABCOUT18082026");         // reordered tokens

        // -------------------------------------------------------------
        // 3. Extension overload
        // -------------------------------------------------------------
        System.out.println("\n--- 3. With extension -----------------------------------");
        checkEq("with ext 'txt'",
                FileNamePatternResolver.resolve("ABCOUTMMddyyyyHHmmss", ts, "txt"),
                "ABCOUT08182026143005.txt");
        checkEq("with ext '.csv'",
                FileNamePatternResolver.resolve("ABCOUTMMddyyyyABSHHmmss", ts, ".csv"),
                "ABCOUT08182026ABS143005.csv");
        checkEq("with ext null",
                FileNamePatternResolver.resolve("ABCOUTyyyyMMddHHmmss", ts, null),
                "ABCOUT20260818143005");

        // -------------------------------------------------------------
        // 4. Quoted DateTimeFormatter pattern (equivalent output)
        // -------------------------------------------------------------
        System.out.println("\n--- 4. Quoted formatter pattern -------------------------");
        for (String p : configured) {
            String quoted = FileNamePatternResolver.toQuotedFormatterPattern(p);
            String viaFormatter = FileNamePatternResolver.toFormatter(p).format(ts);
            System.out.printf("%-26s -> %-32s -> %s%n", p, quoted, viaFormatter);
            checkEq("formatter matches resolve: " + p,
                    viaFormatter, FileNamePatternResolver.resolve(p, ts));
        }

        // -------------------------------------------------------------
        // 5. Regex for matching existing files on disk
        // -------------------------------------------------------------
        System.out.println("\n--- 5. File-name regex ----------------------------------");
        String p5 = "ABCOUTMMddyyyyABSHHmmss";
        System.out.println(p5 + " -> " + FileNamePatternResolver.toFileNameRegex(p5).pattern());
        checkTrue("regex matches generated name",
                FileNamePatternResolver.toFileNameRegex(p5)
                        .matcher(FileNamePatternResolver.resolve(p5, ts)).matches());
        checkTrue("regex rejects foreign name",
                !FileNamePatternResolver.toFileNameRegex(p5).matcher("XYZ123.txt").matches());

        // -------------------------------------------------------------
        // 6. Round-trip: file name back to a timestamp
        // -------------------------------------------------------------
        System.out.println("\n--- 6. Parse back (round-trip) --------------------------");
        LocalDateTime tsNoMillis = ts.withNano(0);
        for (String p : configured) {
            String name = FileNamePatternResolver.resolve(p, tsNoMillis);
            LocalDateTime back = FileNamePatternResolver.parse(name, p);
            System.out.printf("%-26s %-26s -> %s%n", p, name, back);
        }
        checkEq("round-trip full pattern",
                FileNamePatternResolver.parse("ABCOUT08182026ABS143005", "ABCOUTMMddyyyyABSHHmmss")
                        .toString(),
                "2026-08-18T14:30:05");
        checkEq("round-trip 2-digit year",
                FileNamePatternResolver.parse("ABCOUT081826143005", "ABCOUTMMddyyHHmmss").toString(),
                "2026-08-18T14:30:05");
        checkEq("round-trip date only (time defaults to 00:00)",
                FileNamePatternResolver.parse("ABCOUT20260818", "ABCOUTyyyyMMdd").toString(),
                "2026-08-18T00:00");

        // -------------------------------------------------------------
        // 7. Error / edge cases
        // -------------------------------------------------------------
        System.out.println("\n--- 7. Edge cases ---------------------------------------");
        checkEq("null pattern", String.valueOf(FileNamePatternResolver.resolve(null, ts)), "null");
        checkEq("empty pattern", FileNamePatternResolver.resolve("", ts), "");
        checkTrue("hasDateTimeToken true",
                FileNamePatternResolver.hasDateTimeToken("ABCOUTMMddyyyyHHmmss"));
        checkTrue("hasDateTimeToken false",
                !FileNamePatternResolver.hasDateTimeToken("ABCOUT"));
        checkTrue("mismatched name throws", throwsIae(new Runnable() {
            @Override public void run() {
                FileNamePatternResolver.parse("WRONG123", "ABCOUTMMddyyyyHHmmss");
            }
        }));
        checkTrue("null timestamp throws", throwsIae(new Runnable() {
            @Override public void run() {
                FileNamePatternResolver.resolve("ABCOUTyyyyMMdd", (LocalDateTime) null);
            }
        }));

        // 'ABS' must stay literal even though 'S' is a DateTimeFormatter pattern letter
        checkTrue("'ABS' kept as literal",
                FileNamePatternResolver.resolve("ABCOUTMMddyyyyABSHHmmss", ts).contains("ABS"));

        // The naive approach blows up - shows why this class exists
        System.out.println("\n--- 8. Why not DateTimeFormatter.ofPattern directly? ----");
        try {
            java.time.format.DateTimeFormatter.ofPattern("ABCOUTMMddyyyyHHmmss").format(ts);
            System.out.println("naive call unexpectedly succeeded");
        } catch (RuntimeException e) {
            System.out.println("naive call failed as expected: "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
        }

        // -------------------------------------------------------------
        // 9. Real 'now' values (what production would emit right now)
        // -------------------------------------------------------------
        System.out.println("\n--- 9. Using the current time ---------------------------");
        List<String> all = Arrays.asList(configured);
        for (String p : all) {
            System.out.printf("%-26s -> %s%n", p, FileNamePatternResolver.resolve(p));
        }

        System.out.println("\n=========================================================");
        System.out.println(" PASSED: " + passed + "   FAILED: " + failed);
        System.out.println("=========================================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------
    // tiny assert helpers
    // ---------------------------------------------------------------

    private static void check(String pattern, LocalDateTime ts, String expected) {
        checkEq(pattern, FileNamePatternResolver.resolve(pattern, ts), expected);
    }

    private static void checkEq(String label, String actual, String expected) {
        if (expected.equals(actual)) {
            passed++;
            System.out.printf("  [PASS] %-45s %s%n", label, actual);
        } else {
            failed++;
            System.out.printf("  [FAIL] %-45s expected=%s actual=%s%n", label, expected, actual);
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

    private static boolean throwsIae(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }
}
