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
    void expiresWhenTheBaselineReachesUntil() {
        Ignore ignore = new Ignore("a", null, "why", "1.2.0");

        assertThat(ignore.getUntil()).isEqualTo("1.2.0");
        assertThat(ignore.expired("1.1.9")).isFalse();
        assertThat(ignore.expired("1.2.0")).isTrue();
        assertThat(ignore.expired("1.2")).isTrue();
        assertThat(ignore.expired("2.0.0")).isTrue();
        assertThat(ignore.expired(null)).isFalse();
        assertThat(ignore.expired(" ")).isFalse();
        assertThat(new Ignore("a", null, "why").expired("9.9.9")).isFalse();
        assertThat(new Ignore("a", null, "why", " ").expired("9.9.9")).isFalse();
    }

    @Test
    void dottedQualifiersFollowMavenOrdering() {
        Ignore ignore = new Ignore("a", null, "why", "1.2.0");

        assertThat(ignore.expired("1.2.0.CR1")).isFalse();
        assertThat(ignore.expired("1.2.0.Final")).isTrue();
        assertThat(ignore.expired("1.2.0.sp1")).isTrue();
    }

    @Test
    void untilIsAVersion() {
        assertThatThrownBy(() -> new Ignore("a", null, "why", "next").validate())
            .hasMessage("The <until> of the <ignore> of 'a' is not a version: next");
        assertThatCode(() -> new Ignore("a", null, "why", " 1.2.0 ").validate()).doesNotThrowAnyException();
        assertThatCode(() -> new Ignore("a", null, "why", "").validate()).doesNotThrowAnyException();
    }

    @Test
    void valueSemantics() {
        Ignore ignore = new Ignore("a", "b", "c");

        assertThat(ignore).isEqualTo(new Ignore("a", "b", "c")).hasSameHashCodeAs(new Ignore("a", "b", "c"))
            .isNotEqualTo(new Ignore("a", null, "c"));
        assertThat(ignore).hasToString("a#b: c");
        assertThat(new Ignore("a", "b", "c", "1.0")).hasToString("a#b until 1.0: c").isNotEqualTo(ignore);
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
