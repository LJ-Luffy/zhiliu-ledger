import dev.shisui.ledger.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeMap;

/**
 * Offline comparison with an earlier checkout, using the exact same ledger input.
 * This file deliberately calls only the public methods shared with v1.2.1.
 * Logs only fixture IDs and verdicts. Do not use customer receipts as test data.
 */
class ReceiptReplay {
    private static final long AT = 1_798_000_000_000L;

    private static String compare(String[] test) {
        String name = test[2], expected = test[5];
        Source source = SourcesKt.getBySourceName().get(name);
        var fields = new NotificationFields(test[3], "", test[4].replace("\\n", "\n"),
                "", "", null, false, "", 0);
        Notice notice = source == null ? null : fields.notice(
                name, source.getId(), AT, AT, "same-key", AT - 1000, false, 0L);
        Capture captured = notice == null ? null : ReconcileKt.capture(new Ledger(), notice);
        Entry row = captured == null ? null : captured.getLedger().getById().get(captured.getReceiptId());
        String actual = row == null ? "SKIP" : !row.getReview().isEmpty() ? "REVIEW" : row.getKind().name();
        if (!expected.equals(actual)) return expected + " -> " + actual;
        if (Long.parseLong(test[6]) != (row == null ? 0 : row.getAmount())) return actual + " amount";
        if (row != null && test.length > 7 && !"*".equals(test[7]) && !test[7].equals(row.getWho())) return "merchant";
        if (row != null && test.length > 8 && !"*".equals(test[8]) && !test[8].equals(row.getVia())) return "channel";
        return "";
    }

    public static void main(String[] args) throws Exception {
        var seen = new HashSet<String>();
        Map<String,Integer> errors = new TreeMap<>();
        for (String line : Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] test = line.split("\t", -1);
            if (test.length < 7 || test.length > 9 || !test[0].matches("[a-zA-Z0-9_-]+") || !seen.add(test[0]))
                throw new IllegalArgumentException("Invalid or duplicate case at " + seen.size());
            String issue = compare(test);
            if (!issue.isEmpty()) {
                System.out.println(test[0] + "\t" + issue);
                errors.merge(issue, 1, Integer::sum);
            }
        }
        if (seen.isEmpty()) throw new IllegalArgumentException("Empty receipt corpus");
        System.out.println("cases=" + seen.size() + " mismatches=" +
                errors.values().stream().mapToInt(Integer::intValue).sum() + " " + errors);
        if (!errors.isEmpty()) System.exit(1);
    }
}
