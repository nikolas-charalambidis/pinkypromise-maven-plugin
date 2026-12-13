/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.contract.Kind;
import org.junit.jupiter.api.Test;

class IgnoreTest {

    @Test
    void matchesSubjectAndKey() {
        Ignore ignore = new Ignore("scan.threads", "default", "why");

        assertThat(ignore.matches(Kind.PARAM, "scan.threads", "default")).isTrue();
        assertThat(ignore.matches(Kind.PARAM, "scan.threads", "type")).isFalse();
        assertThat(ignore.matches(Kind.PARAM, "scan.threads", null)).isFalse();
        assertThat(ignore.matches(Kind.PARAM, "scan.thread", "default")).isFalse();
    }

    @Test
    void emptyOrStarKeyMatchesAnyChange() {
        assertThat(new Ignore("scan.threads", null, "why").matches(Kind.PARAM, "scan.threads", null)).isTrue();
        assertThat(new Ignore("scan.threads", " ", "why").matches(Kind.PARAM, "scan.threads", "type")).isTrue();
        assertThat(new Ignore("scan.threads", "*", "why").matches(Kind.PARAM, "scan.threads", "type")).isTrue();
    }

    @Test
    void subjectIsAGlob() {
        Ignore ignore = new Ignore("report.*", null, "Inherited from maven-reporting-impl.");

        assertThat(ignore.matches(Kind.PARAM, "report.locale", "default")).isTrue();
        assertThat(ignore.matches(Kind.GOAL, "report", "phase")).isFalse();
        assertThat(ignore.matches(Kind.PARAM, "reportX.locale", "default")).isFalse();
        assertThat(new Ignore("a.b+c", null, "why").matches(Kind.PARAM, "a.b+c", null)).isTrue();
        assertThat(new Ignore("a.b+c", null, "why").matches(Kind.PARAM, "aXb+c", null)).isFalse();
    }

    @Test
    void pluginSubjectMatchesThePluginEntry() {
        Ignore ignore = new Ignore("plugin", "requiredJavaVersion", "why");

        assertThat(ignore.matches(Kind.PLUGIN, "any-maven-plugin", "requiredJavaVersion")).isTrue();
        assertThat(ignore.matches(Kind.GOAL, "plugin", "requiredJavaVersion")).isTrue();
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

    @Test
    void sectionSubjectIsTheSectionAndTheName() {
        Kind pattern = Kind.section("pattern");
        Ignore ignore = new Ignore("pattern AWS *", null, "why");

        assertThat(ignore.matches(pattern, "AWS Access Key", null)).isTrue();
        assertThat(ignore.matches(pattern, "AWS Secret Key", "risk")).isTrue();
        assertThat(ignore.matches(pattern, "JWT", null)).isFalse();
        assertThat(ignore.matches(Kind.section("cli"), "AWS Access Key", null)).isFalse();
        assertThat(new Ignore("AWS Access Key", null, "why").matches(pattern, "AWS Access Key", null)).isFalse();
        assertThat(new Ignore("plugin", null, "why").matches(Kind.section("plugin-id"), "plugin", null)).isFalse();
        assertThat(new Ignore("*", null, "why").matches(pattern, "JWT", null)).isTrue();
    }
}
