/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VersionsTest {

    @ParameterizedTest
    @CsvSource({
        "1.1.0, 1.1.1, PATCH",
        "1.1.5, 1.2.0, MINOR",
        "1.1.5, 2.0.0, MAJOR",
        "1.1.0, 1.1.1-SNAPSHOT, PATCH",
        "1.5.0, 1.6.0, MINOR",
        "1.1, 1.2, MINOR",
        "0.3.0, 0.3.1, PATCH",
        "0.3.0, 0.4.0, MINOR",
        "0.3.0, 1.0.0, MAJOR",
        "1.0.1.CR1, 1.0.1, PATCH" })
    void allowedLevel(String baseline, String target, Level expected) {
        assertThat(Versions.allowedLevel(baseline, target)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "1.2.3, NONE, true, 1.2.4",
        "1.2.3, PATCH, true, 1.2.4",
        "1.2.3, MINOR, true, 1.3.0",
        "1.2.3, MAJOR, true, 2.0.0",
        "1.2, MINOR, true, 1.3.0",
        "1.2.3-rc1, PATCH, true, 1.2.4",
        "0.3.1, PATCH, true, 0.3.2",
        "0.3.1, MINOR, true, 0.4.0",
        "0.3.1, MAJOR, true, 0.4.0",
        "0.3.1, MAJOR, false, 1.0.0" })
    void nextVersion(String baseline, Level level, boolean zeroMajorAllowsBreaking, String expected) {
        assertThat(Versions.nextVersion(baseline, level, zeroMajorAllowsBreaking)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "0.3.1, true", "0.1, true", "0.0.1-SNAPSHOT, true", "1.0.0, false", "10.0.0, false" })
    void initialDevelopment(String version, boolean expected) {
        assertThat(Versions.initialDevelopment(version)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "1.1.0, 1.1.0", "1.1.0, 1.0.9", "1.1.0, 0.0.0-SNAPSHOT" })
    void targetMustBeHigher(String baseline, String target) {
        assertThatThrownBy(() -> Versions.allowedLevel(baseline, target)).hasMessageContaining("not higher");
    }

    @ParameterizedTest
    @CsvSource({
        "3.6.3, 3.9.0, -1", "3.9, 3.9.0, 0", "4.0.0-rc-4, 3.9.9, 1", "3.10.0, 3.9.0, 1", "1.0.1.CR1, 1.0.1, -1",
        "1.0.1, 1.0.1.sp1, -1", "1.0.1.CR1, 1.0.1.sp1, -1", "1.0.1.Final, 1.0.1, 0", "1.0, 1.0.0, 0",
        "1.0.1-SNAPSHOT, 1.0.1, -1", "4.0.0-rc-4, 4.0.0, -1", "' 1.2.0 ', 1.2.0, 0" })
    void compare(String a, String b, int sign) {
        assertThat(Integer.signum(Versions.compare(a, b))).isEqualTo(sign);
    }

    @ParameterizedTest
    @CsvSource({
        "1.8, 8, 0", "1.8, 11, -1", "17, 1.8, 1", "11, 17, -1" })
    void compareJava(String a, String b, int sign) {
        assertThat(Integer.signum(Versions.compareJava(a, b))).isEqualTo(sign);
    }

    @ParameterizedTest
    @CsvSource({
        "1.2.3-rc-1, true", "1.2.3-rc1, true", "1.2.3.CR1, true", "1.2.3.Beta2, true", "1.2.3.M1, true",
        "1.2.3-SNAPSHOT, true", "1.2.3-alpha, true", "1.2.3, false", "1.2.3.Final, false", "1.2.3-ga, false",
        "1.2.3.sp1, false", "1.2.3-internal, false", "1.2.3-1, false", "RELEASE, false" })
    void preReleaseByMavenOrdering(String version, boolean expected) {
        assertThat(Versions.isPreRelease(version, null)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "1.2.3-internal, true", "1.2.3-SNAPSHOT, true", "1.2.3.CR1, false", "1.2.3-rc-1, false", "1.2.3, false",
        "x1.2.3-internal, false" })
    void preReleasePatternAloneDecides(String version, boolean expected) {
        Pattern pattern = Pattern.compile("\\d.*-(internal|SNAPSHOT)");
        assertThat(Versions.isPreRelease(version, pattern)).isEqualTo(expected);
    }
}
