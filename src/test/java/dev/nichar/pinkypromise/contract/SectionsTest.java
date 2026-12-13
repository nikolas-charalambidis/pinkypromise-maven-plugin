/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SectionsTest {

    /** Two pattern names of facepalm, as a test of it would write them. */
    private static final String PATTERNS = """
                                           # Pattern names, the rule ids in facepalm's reports.
                                           pattern "AWS Access Key" risk=90 confidence=95
                                           pattern JWT
                                           """;

    private static final Kind PATTERN = Kind.section("pattern");

    private static final Kind CLI = Kind.section("cli");

    @TempDir
    Path dir;

    @Test
    void readsTheSectionsOfADirectory() throws IOException {
        Files.writeString(dir.resolve("pattern.txt"), PATTERNS);
        Files.writeString(dir.resolve("cli.txt"), "cli --threads property=threads\r\n");
        Files.writeString(dir.resolve("README.md"), "not a section");
        Files.createDirectories(dir.resolve("nested.txt"));

        Map<Kind, List<Entry>> sections = Sections.read(dir);

        assertThat(sections).containsOnlyKeys(CLI, PATTERN);
        assertThat(sections.keySet()).containsExactly(CLI, PATTERN);
        assertThat(sections.get(PATTERN)).containsExactly(
            new Entry(PATTERN, "AWS Access Key", Map.of("risk", "90", "confidence", "95")),
            new Entry(PATTERN, "JWT", Map.of()));
        assertThat(sections.get(CLI)).containsExactly(new Entry(CLI, "--threads", Map.of("property", "threads")));
    }

    @Test
    void missingDirectoryHasNoSections() throws IOException {
        assertThat(Sections.read(dir.resolve("missing"))).isEmpty();
    }

    @Test
    void emptySectionFileIsASectionWithoutLines() throws IOException {
        Files.writeString(dir.resolve("pattern.txt"), "");

        assertThat(Sections.read(dir)).containsEntry(PATTERN, List.of());
    }

    @Test
    void invalidSectionFileNameIsAnError() throws IOException {
        Files.writeString(dir.resolve("Patterns.txt"), "");

        assertThatThrownBy(() -> Sections.read(dir)).isInstanceOf(IOException.class)
            .hasMessageStartingWith("Invalid section Patterns.txt: Invalid section name 'Patterns'");
    }

    @Test
    void lineOfAnotherSectionIsAnError() throws IOException {
        Files.writeString(dir.resolve("pattern.txt"), "pattern JWT\ncli --threads\n");

        assertThatThrownBy(() -> Sections.read(dir)).isInstanceOf(IOException.class)
            .hasMessage("Invalid section pattern.txt: Line 2: expected the section name 'pattern' as the first word, "
                + "not 'cli'");
    }

    @Test
    void readsTheSectionsOfAJar() throws IOException {
        Path jar = dir.resolve("demo-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            entry(zip, "META-INF/pinkypromise/plugin-contract.txt", "plugin demo\n");
            zip.putNextEntry(new ZipEntry(Sections.JAR_DIRECTORY));
            zip.closeEntry();
            entry(zip, Sections.JAR_DIRECTORY + "pattern.txt", PATTERNS);
            entry(zip, Sections.JAR_DIRECTORY + "notes.md", "not a section");
            entry(zip, Sections.JAR_DIRECTORY + "nested/cli.txt", "cli --threads\n");
            entry(zip, "META-INF/other.txt", "other");
        }

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            assertThat(Sections.read(zip)).containsOnlyKeys(PATTERN);
        }
    }

    @Test
    void withAddsTheLinesAndTheSectionsToTheSchema() {
        Contract contract = ContractFormat.parse("plugin demo goalPrefix=demo\n");
        Entry jwt = new Entry(PATTERN, "JWT", Map.of());

        Contract extended = Sections.with(contract, Map.of(PATTERN, List.of(jwt), CLI, List.of()));

        assertThat(extended.entries()).containsExactly(contract.entries().get(0), jwt);
        assertThat(extended.schema().has(PATTERN)).isTrue();
        assertThat(extended.schema().has(CLI)).isTrue();
        assertThat(extended.schema().has(PATTERN, "risk")).isFalse();
        assertThat(extended.schema().has(Kind.PARAM, "type")).isTrue();
        assertThat(Sections.with(contract, Map.of())).isEqualTo(contract);
    }

    private static void entry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
