/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.report;

import static org.assertj.core.api.Assertions.assertThat;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.contract.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportTest {

    private static final Change DEFAULT = new Change(Kind.PARAM, "run.skip", "default", "false", "true", Level.MAJOR,
        "builds that rely on the default behave differently", null);

    private static final Change ADDED = new Change(Kind.GOAL, "other", null, null, "goal other", Level.MINOR,
        "new goal", null);

    @Test
    void violation() {
        Report report = new Report("1.1.0", List.of(DEFAULT, ADDED), Level.MINOR);

        assertThat(report.level()).isEqualTo(Level.MAJOR);
        assertThat(report.violated()).isTrue();
        assertThat(report.verdict())
            .isEqualTo("Needs a major release, but the target version allows only minor changes.");
        assertThat(report.consoleLines()).containsExactly(
            "[major] param run.skip: default changed from false to true "
                + "(builds that rely on the default behave differently)",
            "[minor] goal other: added (new goal)");
        assertThat(report.markdown()).contains("compared with 1.1.0.", "**Needs a major release",
            "| major | `param run.skip: default changed from false to true` |");
    }

    @Test
    void nextVersion() {
        Report report = new Report("1.1.0", List.of(ADDED), Level.MINOR, List.of(), "1.2.0");

        assertThat(report.nextVersionNote()).isEqualTo("Next version: 1.2.0.");
        assertThat(report.markdown()).contains("Needs: minor (allowed: minor).\n\nNext version: 1.2.0.\n");
        assertThat(report.json()).contains("\"violated\": false,\n  \"nextVersion\": \"1.2.0\",\n");
    }

    @Test
    void unknownNextVersionIsOmitted() {
        Report report = new Report("old.txt", List.of(ADDED), Level.MINOR);

        assertThat(report.nextVersionNote()).isNull();
        assertThat(report.markdown()).doesNotContain("Next version");
        assertThat(report.json()).doesNotContain("nextVersion");
    }

    @Test
    void ignoredChange() {
        Report report = new Report("1.1.0", List.of(DEFAULT.ignore("On | purpose")), Level.PATCH);

        assertThat(report.violated()).isFalse();
        assertThat(report.verdict()).isEqualTo("Needs: none (allowed: patch).");
        assertThat(report.consoleLines()).singleElement().asString().endsWith(" - ignored: On | purpose");
        assertThat(report.markdown()).contains("ignored: On \\| purpose");
    }

    @Test
    void withoutAllowedLevel() {
        Report report = new Report("old.txt", List.of(DEFAULT, ADDED), null);

        assertThat(report.level()).isEqualTo(Level.MAJOR);
        assertThat(report.violated()).isFalse();
        assertThat(report.exceeds(DEFAULT)).isFalse();
        assertThat(report.verdict()).isEqualTo("Needs: major.");
        assertThat(report.markdown()).contains("compared with old.txt.", "\nNeeds: major.\n");
        assertThat(report.json()).contains("\"level\": \"major\",\n  \"allowed\": null,\n  \"violated\": false,");
    }

    @Test
    void noChanges() {
        Report report = new Report("plugin.xml", List.of(), Level.PATCH);

        assertThat(report.markdown()).contains("No changes.");
        assertThat(report.json()).isEqualTo("""
                                            {
                                              "baseline": "plugin.xml",
                                              "level": "none",
                                              "allowed": "patch",
                                              "violated": false,
                                              "notComparable": [],
                                              "changes": []
                                            }
                                            """);
    }

    @Test
    void notComparable() {
        Report report = new Report("1.0.0", List.of(ADDED), Level.MINOR, List.of("param key example", "type lines"));

        assertThat(report.notComparableNote())
            .isEqualTo("Not comparable with 1.0.0, as only one of the contracts can have them: param key example, "
                + "type lines.");
        assertThat(report.markdown()).contains("\n" + report.notComparableNote() + "\n");
        assertThat(report.json()).contains("\"notComparable\": [\"param key example\", \"type lines\"],\n");
        assertThat(new Report("1.0.0", List.of(), Level.MINOR).notComparableNote()).isNull();
    }

    @Test
    void json() {
        Change quoted = new Change(Kind.PARAM, "a.b", "default", null, "say \"hi\"\n\u0001\t\\", Level.MAJOR, "r",
            "why");
        Report report = new Report("1.0.0", List.of(quoted), Level.MAJOR);

        assertThat(report.json()).contains("\"violated\": false",
            "{\"kind\": \"param\", \"name\": \"a.b\", \"key\": \"default\", \"old\": null, "
                + "\"new\": \"say \\\"hi\\\"\\n\\u0001\\t\\\\\", \"level\": \"major\", \"reason\": \"r\", "
                + "\"ignored\": true, \"justification\": \"why\"}");
    }

    @Test
    void markdownIsCapped() {
        List<Change> many = new ArrayList<>();
        for (int i = 0; i < Report.MAX_LISTED + 5; i++) {
            many.add(ADDED);
        }

        assertThat(new Report("1.0.0", many, Level.MAJOR).markdown()).contains("... and 5 more.");
    }
}
