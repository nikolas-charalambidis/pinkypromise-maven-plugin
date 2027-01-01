/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.report;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.ContractComparator;
import dev.nichar.pinkypromise.compare.Level;
import java.util.List;
import java.util.Locale;

/**
 * Result of a contract check, and its console, Markdown and JSON renderings.
 *
 * @param baseline what was compared with, e.g. {@code 1.1.0}
 * @param changes the changes, ignored ones included
 * @param allowed the highest level the target version allows, or {@code null} when nothing limits it: the report
 * then only tells the level the changes need
 * @param notComparable the kinds of lines and keys only one of the contracts can have, so they were not compared
 * @param nextVersion the suggested next version, the baseline version raised by the needed level, or {@code null}
 * when the baseline version is unknown
 */
public record Report(String baseline, List<Change> changes, Level allowed, List<String> notComparable,
        String nextVersion) {

    /** At most this many changes are listed in the Markdown summary, which GitHub limits in size. */
    static final int MAX_LISTED = 200;

    /**
     * Creates a report with unmodifiable copies of the lists.
     */
    public Report {
        changes = List.copyOf(changes);
        notComparable = List.copyOf(notComparable);
    }

    /**
     * Creates a report without a suggested next version.
     *
     * @param baseline what was compared with, e.g. {@code 1.1.0}
     * @param changes the changes, ignored ones included
     * @param allowed the highest level the target version allows, or {@code null} when nothing limits it
     * @param notComparable the kinds of lines and keys only one of the contracts can have
     */
    public Report(String baseline, List<Change> changes, Level allowed, List<String> notComparable) {
        this(baseline, changes, allowed, notComparable, null);
    }

    /**
     * Creates a report where everything was compared.
     *
     * @param baseline what was compared with, e.g. {@code 1.1.0}
     * @param changes the changes, ignored ones included
     * @param allowed the highest level the target version allows
     */
    public Report(String baseline, List<Change> changes, Level allowed) {
        this(baseline, changes, allowed, List.of(), null);
    }

    /**
     * Returns the one-line note on what was not compared.
     *
     * @return e.g. {@code Not comparable with 1.0.0, as only one of the contracts can have them: param key example.},
     * or {@code null} when everything was compared
     */
    public String notComparableNote() {
        if (notComparable.isEmpty()) {
            return null;
        }
        return "Not comparable with " + baseline + ", as only one of the contracts can have them: "
            + String.join(", ", notComparable) + ".";
    }

    /**
     * Returns the level the changes need.
     *
     * @return the highest level of the changes that are not ignored
     */
    public Level level() {
        return ContractComparator.level(changes);
    }

    /**
     * Tells whether the changes need more than the target version allows.
     *
     * @return {@code true} when the check fails
     */
    public boolean violated() {
        return allowed != null && level().exceeds(allowed);
    }

    /**
     * Tells whether a change needs more than the target version allows.
     *
     * @param change one of the changes
     * @return {@code true} when the change is not ignored and its level exceeds the allowed one
     */
    public boolean exceeds(Change change) {
        return allowed != null && change.effectiveLevel().exceeds(allowed);
    }

    /**
     * Returns the one-line verdict.
     *
     * @return e.g. {@code Needs a major release, but the target version allows only minor changes.}, or
     * {@code Needs: minor.} when nothing limits the level
     */
    public String verdict() {
        Level level = level();
        if (allowed == null) {
            return String.format(Locale.ROOT, "Needs: %s.", level.label());
        }
        if (violated()) {
            return String.format(Locale.ROOT, "Needs a %s release, but the target version allows only %s changes.",
                level.label(), allowed.label());
        }
        return String.format(Locale.ROOT, "Needs: %s (allowed: %s).", level.label(), allowed.label());
    }

    /**
     * Returns the one-line note on the suggested next version.
     *
     * @return e.g. {@code Next version: 1.3.0.}, or {@code null} when the baseline version is unknown
     */
    public String nextVersionNote() {
        return nextVersion != null ? "Next version: " + nextVersion + "." : null;
    }

    /**
     * Renders the report for the console, one line per change.
     *
     * @return the lines
     */
    public List<String> consoleLines() {
        return changes.stream().map(Report::consoleLine).toList();
    }

    private static String consoleLine(Change change) {
        String line = String.format(Locale.ROOT, "[%s] %s (%s)", change.level().label(), change.describe(),
            change.reason());
        return change.ignored() ? line + " - ignored: " + change.justification() : line;
    }

    /**
     * Renders the report as Markdown, e.g. for {@code $GITHUB_STEP_SUMMARY}.
     *
     * @return the Markdown
     */
    public String markdown() {
        StringBuilder out = new StringBuilder("## Plugin contract\n\n");
        out.append("Goals, parameters, `-D` properties, types and defaults, compared with ")
            .append(escape(baseline)).append(".\n\n");
        out.append(violated() ? "**" + verdict() + "**" : verdict()).append("\n");
        if (nextVersion != null) {
            out.append('\n').append(escape(nextVersionNote())).append('\n');
        }
        if (!notComparable.isEmpty()) {
            out.append('\n').append(escape(notComparableNote())).append('\n');
        }
        if (changes.isEmpty()) {
            return out.append("\nNo changes.\n").toString();
        }
        out.append("\n| Level | Change | Why |\n|---|---|---|\n");
        changes.stream().limit(MAX_LISTED).forEach(change -> {
            String why = change.ignored()
                ? "~~" + escape(change.reason()) + "~~ ignored: " + escape(change.justification())
                : escape(change.reason());
            out.append("| ").append(change.level().label()).append(" | `").append(change.describe().replace("`", "'"))
                .append("` | ").append(why).append(" |\n");
        });
        if (changes.size() > MAX_LISTED) {
            out.append("\n... and ").append(changes.size() - MAX_LISTED).append(" more.\n");
        }
        return out.toString();
    }

    /**
     * Renders the report as JSON.
     *
     * @return the JSON document
     */
    public String json() {
        StringBuilder out = new StringBuilder("{\n");
        out.append("  \"baseline\": ").append(Json.string(baseline)).append(",\n");
        out.append("  \"level\": ").append(Json.string(level().label())).append(",\n");
        out.append("  \"allowed\": ").append(Json.string(allowed != null ? allowed.label() : null)).append(",\n");
        out.append("  \"violated\": ").append(violated()).append(",\n");
        if (nextVersion != null) {
            out.append("  \"nextVersion\": ").append(Json.string(nextVersion)).append(",\n");
        }
        out.append("  \"notComparable\": [");
        for (int i = 0; i < notComparable.size(); i++) {
            out.append(i == 0 ? "" : ", ").append(Json.string(notComparable.get(i)));
        }
        out.append("],\n");
        out.append("  \"changes\": [");
        for (int i = 0; i < changes.size(); i++) {
            Change change = changes.get(i);
            out.append(i == 0 ? "\n" : ",\n").append("    {");
            out.append("\"kind\": ").append(Json.string(change.kind().keyword()));
            out.append(", \"name\": ").append(Json.string(change.name()));
            out.append(", \"key\": ").append(Json.string(change.key()));
            out.append(", \"old\": ").append(Json.string(change.oldValue()));
            out.append(", \"new\": ").append(Json.string(change.newValue()));
            out.append(", \"level\": ").append(Json.string(change.level().label()));
            out.append(", \"reason\": ").append(Json.string(change.reason()));
            out.append(", \"ignored\": ").append(change.ignored());
            out.append(", \"justification\": ").append(Json.string(change.justification()));
            out.append('}');
        }
        out.append(changes.isEmpty() ? "]\n" : "\n  ]\n").append("}\n");
        return out.toString();
    }

    /** Escapes text for a Markdown table cell. */
    private static String escape(String text) {
        return text.replace("|", "\\|").replace("\n", " ");
    }
}
