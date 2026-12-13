/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContractFormatTest {

    @Test
    void quotesOnlyWhenNeeded() {
        assertThat(ContractFormat.quote("plain")).isEqualTo("plain");
        assertThat(ContractFormat.quote("")).isEqualTo("\"\"");
        assertThat(ContractFormat.quote("a b")).isEqualTo("\"a b\"");
        assertThat(ContractFormat.quote("say \"hi\"")).isEqualTo("\"say \\\"hi\\\"\"");
        assertThat(ContractFormat.quote(".*\\.(png|jar)$")).isEqualTo(".*\\.(png|jar)$");
        assertThat(ContractFormat.quote("C:\\a b")).isEqualTo("\"C:\\a b\"");
    }

    @Test
    void roundTrips() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("type", "java.lang.String");
        attributes.put("default", "a \"quoted\" value\twith tab");
        attributes.put("expression", "C:\\dir with space\\x");
        attributes.put("regex", ".*\\.(png|jar)$");
        attributes.put("empty", "");
        attributes.put("eq", "a=b");
        Contract contract = new Contract(List.of(new Entry(Kind.PLUGIN, "p", Map.of()),
            new Entry(Kind.GOAL, "run", Map.of("phase", "verify")),
            new Entry(Kind.PARAM, "run.x", attributes)));

        String text = ContractFormat.format(contract);

        assertThat(ContractFormat.parse(text)).isEqualTo(contract);
    }

    @Test
    void skipsCommentsAndBlankLines() {
        Contract contract = ContractFormat.parse("# header\n\n  \nplugin p\r\ngoal g phase=verify\n");

        assertThat(contract.entries()).extracting(Entry::id).containsExactly("plugin", "goal g");
    }

    @Test
    void readsTheDeclaredSchema() {
        Contract embedded = ContractFormat.parse("# keys plugin: goalPrefix\n# keys goal:\nplugin p goalPrefix=p\n");

        assertThat(embedded.schema().keys()).containsOnlyKeys(Kind.PLUGIN, Kind.GOAL);
        assertThat(embedded.entries()).extracting(Entry::id).containsExactly("plugin");
        assertThat(ContractFormat.parse("plugin p\n").schema()).isEqualTo(Schema.DESCRIPTOR);
    }

    @Test
    void reportsMalformedLines() {
        assertThatThrownBy(() -> ContractFormat.parse("plugin p\nparam\n")).hasMessageStartingWith("Line 2");
        assertThatThrownBy(() -> ContractFormat.parse("param a.b type\n")).hasMessageContaining("key=value");
        assertThatThrownBy(() -> ContractFormat.parse("param a.b x=\"open\n")).hasMessageContaining("quote");
        assertThatThrownBy(() -> ContractFormat.parse("thing a\n")).hasMessageContaining("thing");
    }

    @Test
    void parsesSectionLinesWithQuotedNames() {
        Kind pattern = Kind.section("pattern");

        List<Entry> entries = ContractFormat.parseSection(pattern,
            "# comment\npattern \"AWS Access Key\" risk=90\n\npattern JWT\n");

        assertThat(entries).containsExactly(new Entry(pattern, "AWS Access Key", Map.of("risk", "90")),
            new Entry(pattern, "JWT", Map.of()));
        assertThat(entries).extracting(Entry::id).containsExactly("pattern/AWS Access Key", "pattern/JWT");
        assertThat(entries).extracting(ContractFormat::format)
            .containsExactly("pattern \"AWS Access Key\" risk=90", "pattern JWT");
    }

    @Test
    void sectionNamesAreUnique() {
        Kind pattern = Kind.section("pattern");

        assertThatThrownBy(() -> ContractFormat.parseSection(pattern, "pattern JWT\npattern JWT risk=1\n"))
            .hasMessage("Line 2: 'JWT' is in the section more than once");
        assertThatThrownBy(() -> ContractFormat.parseSection(pattern, "goal JWT\n"))
            .hasMessage("Line 1: expected the section name 'pattern' as the first word, not 'goal'");
        assertThatThrownBy(() -> ContractFormat.parseSection(pattern, "pattern\n"))
            .hasMessageContaining("expected '<kind> <name>");
    }

    @Test
    void contractFilesHaveNoSectionLines() {
        assertThatThrownBy(() -> ContractFormat.parse("pattern JWT\n"))
            .hasMessage("Line 1: Unknown contract entry kind: pattern");
    }
}
