/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.contract.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BehaviorChangeTest {

    private static final BehaviorChange FAIL_ON_WARNINGS = new BehaviorChange("scan.failOnError", "2.0.0", "major",
        " Also fails on warnings (#456). ");

    @Test
    void countsWhileTheBaselineIsOlder() {
        Change change = FAIL_ON_WARNINGS.toChange("1.9.3");

        assertThat(change.kind()).isEqualTo(Kind.PARAM);
        assertThat(change.name()).isEqualTo("scan.failOnError");
        assertThat(change.key()).isEqualTo(Change.BEHAVIOR);
        assertThat(change.level()).isEqualTo(Level.MAJOR);
        assertThat(change.ignored()).isFalse();
        assertThat(change.reason()).isEqualTo("declared behavior change since 2.0.0");
        assertThat(change.describe())
            .isEqualTo("param scan.failOnError: behavior changed: Also fails on warnings (#456).");
    }

    @ParameterizedTest
    @CsvSource({
        "2.0.0", "2.0.1", "3.0.0" })
    void stopsCountingOnceTheBaselineHasIt(String baseline) {
        assertThat(FAIL_ON_WARNINGS.toChange(baseline)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
        "2.0.0.CR1", "2.0.0-SNAPSHOT" })
    void countsWhileTheBaselineIsAPreReleaseOfSince(String baseline) {
        assertThat(FAIL_ON_WARNINGS.toChange(baseline)).isNotNull();
    }

    @Test
    void stopsCountingFromAServicePackOfSince() {
        assertThat(FAIL_ON_WARNINGS.toChange("2.0.0.sp1")).isNull();
        assertThat(FAIL_ON_WARNINGS.toChange("2.0.0.Final")).isNull();
    }

    @Test
    void countsWhenTheBaselineVersionIsUnknown() {
        assertThat(FAIL_ON_WARNINGS.toChange(null)).isNotNull();
        assertThat(FAIL_ON_WARNINGS.toChange(" ")).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({
        "plugin, plugin", "scan, goal", "scan.skip, param", "scan.patterns.overrides, param",
        "scan.patterns.overrides.regex, param" })
    void kindFollowsTheSubject(String subject, String keyword) {
        assertThat(new BehaviorChange(subject, "1.0.0", "minor", "d").toChange("0.9.0").kind())
            .isEqualTo(Kind.ofKeyword(keyword));
    }

    @Test
    void defaultLevelIsMajor() {
        BehaviorChange configured = new BehaviorChange();

        assertThat(configured).isNotNull();
        assertThat(new BehaviorChange("a", "1.0.0", "Minor", "d").toChange("0.9").level()).isEqualTo(Level.MINOR);
    }

    @Test
    void validates() {
        assertThatCode(FAIL_ON_WARNINGS::validate).doesNotThrowAnyException();
        assertThatThrownBy(() -> new BehaviorChange(" ", "1.0.0", "major", "d").validate())
            .hasMessageContaining("<subject>");
        assertThatThrownBy(() -> new BehaviorChange("a", null, "major", "d").validate())
            .hasMessageContaining("<since>");
        assertThatThrownBy(() -> new BehaviorChange("a", "1.0.0", "major", "").validate())
            .hasMessageContaining("<description>");
        assertThatThrownBy(() -> new BehaviorChange("a", "1.0.0", "none", "d").validate())
            .hasMessageContaining("<level>");
        assertThatThrownBy(() -> new BehaviorChange("a", "1.0.0", "huge", "d").validate())
            .hasMessageContaining("Unknown level");
    }

    @Test
    void valueSemantics() {
        assertThat(FAIL_ON_WARNINGS).isEqualTo(new BehaviorChange("scan.failOnError", "2.0.0", "major",
            " Also fails on warnings (#456). ")).hasSameHashCodeAs(new BehaviorChange("scan.failOnError",
                "2.0.0", "major", " Also fails on warnings (#456). "));
        assertThat(FAIL_ON_WARNINGS.getSubject()).isEqualTo("scan.failOnError");
        assertThat(FAIL_ON_WARNINGS).hasToString(
            "scan.failOnError since 2.0.0 (major):  Also fails on warnings (#456). ");
    }
}
