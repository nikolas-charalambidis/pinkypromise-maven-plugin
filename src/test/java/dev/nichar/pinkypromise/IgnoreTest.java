/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class IgnoreTest {

    @Test
    void matchesSubjectAndKey() {
        Ignore ignore = new Ignore("scan.threads", "default", "why");

        assertThat(ignore.matches("param", "scan.threads", "default")).isTrue();
        assertThat(ignore.matches("param", "scan.threads", "type")).isFalse();
        assertThat(ignore.matches("param", "scan.threads", null)).isFalse();
        assertThat(ignore.matches("param", "scan.thread", "default")).isFalse();
    }

    @Test
    void emptyOrStarKeyMatchesAnyChange() {
        assertThat(new Ignore("scan.threads", null, "why").matches("param", "scan.threads", null)).isTrue();
        assertThat(new Ignore("scan.threads", " ", "why").matches("param", "scan.threads", "type")).isTrue();
        assertThat(new Ignore("scan.threads", "*", "why").matches("param", "scan.threads", "type")).isTrue();
    }

    @Test
    void subjectIsAGlob() {
        Ignore ignore = new Ignore("report.*", null, "Inherited from maven-reporting-impl.");

        assertThat(ignore.matches("param", "report.locale", "default")).isTrue();
        assertThat(ignore.matches("goal", "report", "phase")).isFalse();
        assertThat(ignore.matches("param", "reportX.locale", "default")).isFalse();
        assertThat(new Ignore("a.b+c", null, "why").matches("param", "a.b+c", null)).isTrue();
        assertThat(new Ignore("a.b+c", null, "why").matches("param", "aXb+c", null)).isFalse();
    }

    @Test
    void pluginSubjectMatchesThePluginEntry() {
        Ignore ignore = new Ignore("plugin", "requiredJavaVersion", "why");

        assertThat(ignore.matches("plugin", "any-maven-plugin", "requiredJavaVersion")).isTrue();
        assertThat(ignore.matches("goal", "plugin", "requiredJavaVersion")).isTrue();
    }

    @Test
    void justificationIsMandatory() {
        assertThatThrownBy(() -> new Ignore("a", null, " ").validate()).hasMessageContaining("justification");
        assertThatThrownBy(() -> new Ignore("a", null, null).validate()).hasMessageContaining("justification");
        assertThatThrownBy(() -> new Ignore(null, null, "why").validate()).hasMessageContaining("subject");
        assertThatCode(() -> new Ignore("a", null, "why").validate()).doesNotThrowAnyException();
    }

    @Test
    void valueSemantics() {
        Ignore ignore = new Ignore("a", "b", "c");

        assertThat(ignore).isEqualTo(new Ignore("a", "b", "c")).hasSameHashCodeAs(new Ignore("a", "b", "c"))
            .isNotEqualTo(new Ignore("a", null, "c"));
        assertThat(ignore).hasToString("a#b: c");
        assertThat(new Ignore()).isNotNull();
    }
}
