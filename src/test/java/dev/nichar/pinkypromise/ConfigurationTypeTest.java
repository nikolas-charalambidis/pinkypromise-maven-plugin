/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConfigurationTypeTest {

    @Test
    void mapsTheStrippedTypeByParameterInOrder() {
        List<ConfigurationType> types = List.of(new ConfigurationType(" scan.patterns ", " a.B$C\n"),
            new ConfigurationType("scan.scoring", "a.D"));

        assertThat(ConfigurationType.byParameter(types)).containsExactly(entry("scan.patterns", "a.B$C"),
            entry("scan.scoring", "a.D"));
        assertThat(ConfigurationType.parameters(types)).containsExactly("scan.patterns", "scan.scoring");
        assertThat(ConfigurationType.byParameter(List.of())).isEmpty();
    }

    @Test
    void parameterMappedTwiceFails() {
        List<ConfigurationType> types = List.of(new ConfigurationType("scan.patterns", "a.B"),
            new ConfigurationType("scan.patterns ", "a.C"));

        assertThatThrownBy(() -> ConfigurationType.byParameter(types)).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("The parameter 'scan.patterns' has more than one <configurationType>; keep one");
    }

    @Test
    void missingParameterOrTypeFails() {
        assertThatThrownBy(() -> new ConfigurationType(null, "a.B").validate())
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("A <configurationType> needs a <parameter>, e.g. scan.patterns");
        assertThatThrownBy(() -> new ConfigurationType(" ", "a.B").validate())
            .hasMessageStartingWith("A <configurationType> needs a <parameter>");
        assertThatThrownBy(() -> new ConfigurationType("scan.patterns", null).validate())
            .hasMessage("The <configurationType> of 'scan.patterns' needs a <type>: the class its converter reads");
        assertThatThrownBy(() -> ConfigurationType.byParameter(List.of(new ConfigurationType("scan.patterns", ""))))
            .hasMessageStartingWith("The <configurationType> of 'scan.patterns' needs a <type>");
    }

    @Test
    void emptyMappingIsFilledByMaven() {
        ConfigurationType type = new ConfigurationType();

        assertThat(type.getParameter()).isNull();
        assertThat(type.getType()).isNull();
    }

    @Test
    void valueSemantics() {
        ConfigurationType type = new ConfigurationType("scan.patterns", "a.B");

        assertThat(type).isEqualTo(new ConfigurationType("scan.patterns", "a.B"))
            .hasSameHashCodeAs(new ConfigurationType("scan.patterns", "a.B"))
            .isNotEqualTo(new ConfigurationType("scan.patterns", "a.C"))
            .isNotEqualTo(new ConfigurationType("scan.scoring", "a.B")).isNotEqualTo("scan.patterns");
        assertThat(type.getParameter()).isEqualTo("scan.patterns");
        assertThat(type.getType()).isEqualTo("a.B");
        assertThat(type).hasToString("scan.patterns -> a.B");
    }
}
