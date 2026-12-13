/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SchemaTest {

    @Test
    void descriptorSchemaIsWrittenInContractOrder() {
        assertThat(Schema.DESCRIPTOR.format()).isEqualTo(
            """
            # keys plugin: goalPrefix requiredJavaVersion requiredMavenVersion
            # keys goal: phase requiresProject aggregator threadSafe requiresDependencyResolution \
            requiresDependencyCollection requiresOnline executePhase executeGoal executeLifecycle inheritedByDefault \
            requiresDirectInvocation instantiationStrategy deprecated
            # keys param: alias type required property expression default deprecated
            """);
    }

    @Test
    void roundTrips() {
        assertThat(Schema.parse(Schema.DESCRIPTOR.format())).isEqualTo(Schema.DESCRIPTOR);
    }

    @Test
    void withAddsAKeyAfterTheOthersOrANewKind() {
        Schema schema = new Schema(Map.of(Kind.PARAM, Set.of("type")));

        assertThat(schema.with(Kind.PARAM, "values").keys().get(Kind.PARAM)).containsExactly("type", "values");
        assertThat(schema.with(Kind.GOAL, "phase").format()).isEqualTo("# keys goal: phase\n# keys param: type\n");
        assertThat(schema.keys().get(Kind.PARAM)).containsExactly("type");
    }

    @Test
    void contractWithoutDeclarationHasNoSchema() {
        assertThat(Schema.parse("# Plugin contract\nplugin p\n")).isNull();
    }

    @Test
    void unknownKindsAreLeftOutAndAKindMayHaveNoKeys() {
        Schema schema = Schema.parse(
            "# keys future: a b\n# keys goal:\n# keys plugin\n# keys param:  type   default \n");

        assertThat(schema.keys()).containsOnlyKeys(Kind.PLUGIN, Kind.GOAL, Kind.PARAM);
        assertThat(schema.has(Kind.GOAL)).isTrue();
        assertThat(schema.has(Kind.GOAL, "phase")).isFalse();
        assertThat(schema.has(Kind.PLUGIN)).isTrue();
        assertThat(schema.keys().get(Kind.PARAM)).containsExactly("type", "default");
    }

    @Test
    void onlyKindsAndKeysOfOneSchemaAreNotComparable() {
        Schema older = new Schema(Map.of(Kind.PLUGIN, Set.of("goalPrefix"), Kind.PARAM, Set.of("type", "default")));
        Schema newer = new Schema(Map.of(Kind.PLUGIN, Set.of("goalPrefix", "requiredJavaVersion"),
            Kind.GOAL, Set.of("phase"), Kind.PARAM, Set.of("type")));

        assertThat(older.comparable(newer, Kind.PLUGIN)).isTrue();
        assertThat(older.comparable(newer, Kind.GOAL)).isFalse();
        assertThat(newer.comparable(older, Kind.GOAL, "phase")).isFalse();
        assertThat(older.comparable(newer, Kind.PLUGIN, "goalPrefix")).isTrue();
        assertThat(older.comparable(newer, Kind.PLUGIN, "requiredJavaVersion")).isFalse();
        assertThat(newer.comparable(older, Kind.PARAM, "default")).isFalse();
        // Neither declares it: compared, so an unknown key is still reported.
        assertThat(older.comparable(newer, Kind.PARAM, "unknown")).isTrue();
    }

    @Test
    void sectionsAreKindsWithoutDeclaredKeys() {
        Kind pattern = Kind.section("pattern");
        Schema schema = Schema.DESCRIPTOR.with(pattern);

        assertThat(schema.with(pattern)).isSameAs(schema);
        assertThat(schema.keys().keySet()).containsExactly(Kind.PLUGIN, Kind.GOAL, Kind.PARAM, pattern);
        assertThat(schema.has(pattern)).isTrue();
        assertThat(schema.comparable(Schema.DESCRIPTOR, pattern)).isFalse();
        assertThat(schema.comparable(Schema.DESCRIPTOR.with(pattern), pattern, "risk")).isTrue();
        assertThat(Schema.DESCRIPTOR.format()).doesNotContain("pattern");
    }
}
