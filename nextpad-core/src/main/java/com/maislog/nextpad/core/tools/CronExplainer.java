package com.maislog.nextpad.core.tools;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Explains cron expressions in plain English and lists the next run times.
 *
 * <p>Supports standard 5-field crontab lines (minute hour day-of-month month day-of-week [command]),
 * 6-field expressions with a leading seconds field (Spring/Quartz style), month and weekday names,
 * ranges, steps, lists, {@code ?}, and the {@code @yearly}/{@code @daily}/... macros.
 * Day-of-month and day-of-week follow Vixie cron: when both are restricted, either may match.
 */
public final class CronExplainer {

    private static final String[] MONTH_NAMES = {"January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"};
    private static final String[] DAY_NAMES = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    private static final Map<String, String> MACROS = Map.of(
            "@yearly", "0 0 1 1 *",
            "@annually", "0 0 1 1 *",
            "@monthly", "0 0 1 * *",
            "@weekly", "0 0 * * 0",
            "@daily", "0 0 * * *",
            "@midnight", "0 0 * * *",
            "@hourly", "0 * * * *");
    private static final DateTimeFormatter RUN_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss  EEE", Locale.ENGLISH);
    private static final int RUN_COUNT = 10;

    private final Clock clock;

    public CronExplainer() {
        this(Clock.systemDefaultZone());
    }

    public CronExplainer(Clock clock) {
        this.clock = clock;
    }

    /** One parsed field: its raw text, allowed values and whether it starts with '*' (Vixie day matching). */
    private record Field(String label, String raw, BitSet values, boolean star) {
        boolean matches(int v) {
            return values.get(v);
        }
    }

    private enum Kind {
        SECOND("second", 0, 59), MINUTE("minute", 0, 59), HOUR("hour", 0, 23),
        DAY_OF_MONTH("day-of-month", 1, 31), MONTH("month", 1, 12), DAY_OF_WEEK("day-of-week", 0, 6);

        final String unit;
        final int min;
        final int max;

        Kind(String unit, int min, int max) {
            this.unit = unit;
            this.min = min;
            this.max = max;
        }
    }

    /**
     * Explains a cron expression or crontab line and returns a readable report.
     *
     * @throws IllegalArgumentException if the line is not a valid cron expression
     */
    public String explain(String input) {
        String line = input.strip();
        if (line.isEmpty() || line.startsWith("#")) {
            throw new IllegalArgumentException("Put the cursor on (or select) a cron line, e.g. */5 * * * * /path/to/job.sh");
        }
        String[] tokens = line.split("\\s+");

        if (tokens[0].startsWith("@")) {
            String macro = tokens[0].toLowerCase(Locale.ROOT);
            String command = String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length));
            if (macro.equals("@reboot")) {
                return header(tokens[0], command) + "\"At system startup.\"\n\n(@reboot jobs have no schedule.)\n";
            }
            String expanded = MACROS.get(macro);
            if (expanded == null) {
                throw new IllegalArgumentException("Unknown macro " + tokens[0] + ". Known: @reboot, " + String.join(", ", MACROS.keySet()));
            }
            return report(expanded + " (" + tokens[0] + ")", expanded.split(" "), false, command);
        }

        if (tokens.length < 5) {
            throw new IllegalArgumentException("A cron expression needs 5 fields (minute hour day-of-month month day-of-week), found " + tokens.length + ".");
        }
        boolean withSeconds = tokens.length == 6 && isValidField(tokens[5], Kind.DAY_OF_WEEK);
        int fieldCount = withSeconds ? 6 : 5;
        String expression = String.join(" ", Arrays.copyOfRange(tokens, 0, fieldCount));
        String command = String.join(" ", Arrays.copyOfRange(tokens, fieldCount, tokens.length));
        return report(expression, Arrays.copyOfRange(tokens, 0, fieldCount), withSeconds, command);
    }

    private String report(String shownExpression, String[] fields, boolean withSeconds, String command) {
        int i = 0;
        Field second = withSeconds ? parseField(fields[i++], Kind.SECOND) : parseField("0", Kind.SECOND);
        Field minute = parseField(fields[i++], Kind.MINUTE);
        Field hour = parseField(fields[i++], Kind.HOUR);
        Field dom = parseField(fields[i++], Kind.DAY_OF_MONTH);
        Field month = parseField(fields[i++], Kind.MONTH);
        Field dow = parseField(fields[i], Kind.DAY_OF_WEEK);

        StringBuilder out = new StringBuilder(header(shownExpression, command));
        out.append('"').append(describe(second, minute, hour, dom, month, dow, withSeconds)).append("\"\n\n");

        out.append("Fields\n");
        if (withSeconds) {
            appendField(out, second, Kind.SECOND);
        }
        appendField(out, minute, Kind.MINUTE);
        appendField(out, hour, Kind.HOUR);
        appendField(out, dom, Kind.DAY_OF_MONTH);
        appendField(out, month, Kind.MONTH);
        appendField(out, dow, Kind.DAY_OF_WEEK);
        if (!dom.star() && !dow.star()) {
            out.append("  Note: day-of-month and day-of-week are both set, so the job runs when EITHER matches.\n");
        }

        ZoneId zone = clock.getZone();
        List<ZonedDateTime> runs = nextRuns(second, minute, hour, dom, month, dow, withSeconds);
        out.append("\nNext ").append(RUN_COUNT).append(" runs (").append(zone.getId()).append(")\n");
        if (runs.isEmpty()) {
            out.append("  Never: no date matches this schedule.\n");
        }
        for (ZonedDateTime run : runs) {
            out.append("  ").append(RUN_FORMAT.format(run)).append('\n');
        }
        return out.toString();
    }

    private static String header(String expression, String command) {
        StringBuilder sb = new StringBuilder("Cron expression: ").append(expression).append('\n');
        if (command != null && !command.isBlank()) {
            sb.append("Command:         ").append(command).append('\n');
        }
        return sb.append('\n').toString();
    }

    private static void appendField(StringBuilder out, Field field, Kind kind) {
        String meaning = field.raw().equals("*") || field.raw().equals("?")
                ? "every " + kind.unit
                : describeParts(field.raw(), kind);
        out.append(String.format("  %-13s %-12s %s\n", kind.unit, field.raw(), meaning));
    }

    // ------------------------------------------------------------------ description

    private static String describe(Field second, Field minute, Field hour, Field dom, Field month, Field dow, boolean withSeconds) {
        StringBuilder sb = new StringBuilder("At ");
        List<Integer> secs = singles(second.raw());
        List<Integer> mins = singles(minute.raw());
        List<Integer> hours = singles(hour.raw());
        boolean simpleSeconds = secs != null && secs.size() == 1;

        if (simpleSeconds && mins != null && mins.size() == 1 && hours != null && hours.size() * mins.size() <= 6) {
            // At 09:00, 13:00 and 17:00
            List<String> times = new ArrayList<>();
            for (int h : hours) {
                String t = String.format("%02d:%02d", h, mins.get(0));
                if (withSeconds && secs.get(0) != 0) {
                    t += String.format(":%02d", secs.get(0));
                }
                times.add(t);
            }
            sb.append(joinAnd(times));
        } else {
            if (withSeconds && !(simpleSeconds && secs.get(0) == 0)) {
                sb.append(phrase(second, Kind.SECOND)).append(" past ");
            }
            sb.append(phrase(minute, Kind.MINUTE));
            if (!isStar(hour.raw())) {
                sb.append(" past ").append(phrase(hour, Kind.HOUR));
            }
        }

        boolean domSet = !isStar(dom.raw());
        boolean dowSet = !isStar(dow.raw());
        if (domSet) {
            sb.append(" on ").append(phrase(dom, Kind.DAY_OF_MONTH));
        }
        if (dowSet) {
            sb.append(domSet ? " or on " : " on ").append(describeParts(dow.raw(), Kind.DAY_OF_WEEK));
        }
        if (!isStar(month.raw())) {
            sb.append(" in ").append(describeParts(month.raw(), Kind.MONTH));
        }
        return sb.append('.').toString();
    }

    /** "every minute", "minute 5 and 10", "every 15th minute" ... */
    private static String phrase(Field field, Kind kind) {
        if (isStar(field.raw())) {
            return "every " + kind.unit;
        }
        if (singles(field.raw()) != null) {
            return kind.unit + " " + describeParts(field.raw(), kind);
        }
        return describeParts(field.raw(), kind);
    }

    private static String describeParts(String raw, Kind kind) {
        List<String> parts = new ArrayList<>();
        for (String part : raw.split(",")) {
            parts.add(describePart(part, kind));
        }
        return joinAnd(parts);
    }

    private static String describePart(String part, Kind kind) {
        String base = part;
        Integer step = null;
        int slash = part.indexOf('/');
        if (slash >= 0) {
            base = part.substring(0, slash);
            step = Integer.parseInt(part.substring(slash + 1));
        }
        boolean named = kind == Kind.MONTH || kind == Kind.DAY_OF_WEEK;
        String every = step == null ? "every " + kind.unit : "every " + ordinal(step) + " " + kind.unit;

        if (base.equals("*") || base.equals("?")) {
            return every;
        }
        int dash = base.indexOf('-');
        if (dash > 0) {
            String from = name(parseValue(base.substring(0, dash), kind), kind);
            String to = name(parseValue(base.substring(dash + 1), kind), kind);
            if (step == null && named) {
                return from + " through " + to;
            }
            return every + " from " + from + " through " + to;
        }
        String value = name(parseValue(base, kind), kind);
        if (step != null) {
            return every + " from " + value + " through " + name(kind.max, kind);
        }
        return value;
    }

    private static String name(int value, Kind kind) {
        return switch (kind) {
            case MONTH -> MONTH_NAMES[value - 1];
            case DAY_OF_WEEK -> DAY_NAMES[value % 7];
            default -> String.valueOf(value);
        };
    }

    /** The values when the field is a plain list of numbers (no ranges/steps/names), else null. */
    private static List<Integer> singles(String raw) {
        List<Integer> values = new ArrayList<>();
        for (String part : raw.split(",")) {
            if (!part.matches("\\d+")) {
                return null;
            }
            values.add(Integer.parseInt(part));
        }
        values.sort(Integer::compare);
        return values;
    }

    private static boolean isStar(String raw) {
        return raw.equals("*") || raw.equals("?");
    }

    private static String ordinal(int n) {
        int mod100 = n % 100;
        String suffix = (mod100 >= 11 && mod100 <= 13) ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + suffix;
    }

    private static String joinAnd(List<String> items) {
        if (items.size() == 1) {
            return items.get(0);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.get(items.size() - 1);
    }

    // ------------------------------------------------------------------ parsing

    private static boolean isValidField(String raw, Kind kind) {
        try {
            parseField(raw, kind);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Field parseField(String raw, Kind kind) {
        if (raw.matches(".*[LW#].*") && !raw.matches("(?i).*[a-z]{3}.*")) {
            throw new IllegalArgumentException("The Quartz special characters L, W and # are not supported (" + kind.unit + " field: " + raw + ").");
        }
        BitSet values = new BitSet();
        for (String part : raw.split(",", -1)) {
            if (part.isEmpty()) {
                throw new IllegalArgumentException("Empty value in " + kind.unit + " field: " + raw);
            }
            String base = part;
            int step = 1;
            int slash = part.indexOf('/');
            if (slash >= 0) {
                base = part.substring(0, slash);
                try {
                    step = Integer.parseInt(part.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid step in " + kind.unit + " field: " + part);
                }
                if (step <= 0) {
                    throw new IllegalArgumentException("Step must be positive in " + kind.unit + " field: " + part);
                }
            }
            int from;
            int to;
            if (base.equals("*") || base.equals("?")) {
                from = kind.min;
                to = kind == Kind.DAY_OF_WEEK ? 6 : kind.max;
            } else if (base.indexOf('-') > 0) {
                int dash = base.indexOf('-');
                from = parseValue(base.substring(0, dash), kind);
                to = parseValue(base.substring(dash + 1), kind);
                if (kind == Kind.DAY_OF_WEEK && to == 0 && from > 0) {
                    to = 7; // e.g. FRI-SUN
                }
                if (from > to) {
                    throw new IllegalArgumentException("Range goes backwards in " + kind.unit + " field: " + part);
                }
            } else {
                from = parseValue(base, kind);
                to = slash >= 0 ? kind.max : from;
            }
            for (int v = from; v <= to; v += step) {
                values.set(kind == Kind.DAY_OF_WEEK ? v % 7 : v);
            }
        }
        return new Field(kind.unit, raw, values, raw.startsWith("*") || raw.startsWith("?"));
    }

    private static int parseValue(String text, Kind kind) {
        String upper = text.toUpperCase(Locale.ROOT);
        if (kind == Kind.MONTH || kind == Kind.DAY_OF_WEEK) {
            String[] names = kind == Kind.MONTH ? MONTH_NAMES : DAY_NAMES;
            for (int i = 0; i < names.length; i++) {
                if (names[i].substring(0, 3).toUpperCase(Locale.ROOT).equals(upper)) {
                    return kind == Kind.MONTH ? i + 1 : i;
                }
            }
        }
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid value '" + text + "' in " + kind.unit + " field.");
        }
        int max = kind == Kind.DAY_OF_WEEK ? 7 : kind.max; // 7 is also Sunday
        if (value < kind.min || value > max) {
            throw new IllegalArgumentException("Value " + value + " is out of range for " + kind.unit
                    + " (" + kind.min + "-" + max + ").");
        }
        return value;
    }

    // ------------------------------------------------------------------ next runs

    private List<ZonedDateTime> nextRuns(Field second, Field minute, Field hour, Field dom, Field month, Field dow,
                                         boolean withSeconds) {
        ZoneId zone = clock.getZone();
        LocalDateTime t = LocalDateTime.now(clock).truncatedTo(withSeconds ? ChronoUnit.SECONDS : ChronoUnit.MINUTES)
                .plus(1, withSeconds ? ChronoUnit.SECONDS : ChronoUnit.MINUTES);
        LocalDateTime limit = t.plusYears(10);
        List<ZonedDateTime> runs = new ArrayList<>();

        while (runs.size() < RUN_COUNT && t.isBefore(limit)) {
            if (!month.matches(t.getMonthValue())) {
                t = t.withDayOfMonth(1).toLocalDate().plusMonths(1).atStartOfDay();
            } else if (!dayMatches(t, dom, dow)) {
                t = t.toLocalDate().plusDays(1).atStartOfDay();
            } else if (!hour.matches(t.getHour())) {
                t = t.truncatedTo(ChronoUnit.HOURS).plusHours(1);
            } else if (!minute.matches(t.getMinute())) {
                t = t.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1);
            } else if (!second.matches(t.getSecond())) {
                t = t.plusSeconds(1);
            } else {
                runs.add(t.atZone(zone));
                t = t.plus(1, withSeconds ? ChronoUnit.SECONDS : ChronoUnit.MINUTES);
            }
        }
        return runs;
    }

    private static boolean dayMatches(LocalDateTime t, Field dom, Field dow) {
        boolean domOk = dom.matches(t.getDayOfMonth());
        boolean dowOk = dow.matches(t.getDayOfWeek().getValue() % 7);
        return (dom.star() || dow.star()) ? (domOk && dowOk) : (domOk || dowOk);
    }
}
