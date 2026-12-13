/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KindTest {

    @Test
    void builtInKindsHaveTheirKeywords() {
        assertThat(Kind.builtIns()).extracting(Kind::keyword).containsExactly("plugin", "goal", "param");
        assertThat(Kind.ofKeyword("goal")).isEqualTo(Kind.GOAL).hasToString("goal");
        assertThat(Kind.GOAL.section()).isFalse();
        assertThat(Kind.isBuiltIn("param")).isTrue();
        assertThat(Kind.isBuiltIn("pattern")).isFalse();
    }

    @Test
    void unknownBuiltInKindIsAnError() {
        assertThatThrownBy(() -> Kind.ofKeyword("pattern")).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Unknown contract entry kind: pattern");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "pattern", "report-field", "cli-option2", "a", "x1-2" })
    void validSectionNames(String name) {
        Kind kind = Kind.section(name);

        assertThat(kind.keyword()).isEqualTo(name);
        assertThat(kind.section()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "Pattern", "1pattern", "-a", "a-", "a--b", "a_b", "a b", "a.b", "pattern\n" })
    void invalidSectionNames(String name) {
        assertThatThrownBy(() -> Kind.section(name)).isInstanceOf(IllegalArgumentException.class)
            .hasMessageStartingWith("Invalid section name");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "plugin", "goal", "param" })
    void sectionsCannotBeNamedLikeBuiltInKinds(String name) {
        assertThatThrownBy(() -> Kind.section(name)).hasMessageContaining("are the kinds of the plugin descriptor");
    }

    @Test
    void sectionIsNeverABuiltInKind() {
        assertThat(Kind.section("pattern")).isEqualTo(Kind.section("pattern")).isNotEqualTo(Kind.GOAL);
    }

    @Test
    void builtInKindsSortFirstThenSectionsByName() {
        List<Kind> kinds = new ArrayList<>(List.of(Kind.section("pattern"), Kind.PARAM, Kind.section("cli"),
            Kind.PLUGIN, Kind.GOAL));
        Collections.sort(kinds);

        assertThat(kinds).extracting(Kind::keyword).containsExactly("plugin", "goal", "param", "cli", "pattern");
        assertThat(Kind.section("cli")).isGreaterThan(Kind.PARAM);
        assertThat(Kind.PLUGIN).isLessThan(Kind.section("a"));
    }
}
