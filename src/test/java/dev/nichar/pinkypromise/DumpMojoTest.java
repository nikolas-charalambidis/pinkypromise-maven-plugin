/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DumpMojoTest {

    private static final String HEADER = """
                                         # Plugin contract of demo-maven-plugin, generated from META-INF/maven/plugin.xml. Do not edit.
                                         # Regenerate with: mvn process-classes pinkypromise:dump
                                         """;

    @TempDir
    Path dir;

    private final MojoHarness harness = new MojoHarness();

    private DumpMojo mojo;

    private Path contract;

    @BeforeEach
    void setUp() throws IOException {
        mojo = harness.prepare(new DumpMojo(), dir.resolve("plugin.xml"));
        contract = dir.resolve("src/main/contract/plugin-contract.txt");
        mojo.contractFile = contract.toFile();
    }

    @Test
    void writesTheContractOnceAndKeepsAnUnchangedOne() throws Exception {
        mojo.execute();

        assertThat(contract).hasContent(HEADER + MojoHarness.CONTRACT);
        assertThat(harness.lines("info")).containsExactly("Contract written: " + contract);

        mojo.execute();

        assertThat(harness.lines("info")).last().isEqualTo("Contract unchanged: " + contract);
    }

    @Test
    void overwritesAStaleContract() throws Exception {
        Files.createDirectories(contract.getParent());
        Files.writeString(contract, "plugin old\n");

        mojo.execute();

        assertThat(contract).hasContent(HEADER + MojoHarness.CONTRACT);
    }

    @Test
    void unwritableContractIsAnError() throws IOException {
        Files.writeString(dir.resolve("src"), "a file, not a directory");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot write ");
    }

    @Test
    void runsWithoutProject() throws Exception {
        mojo.project = null;

        mojo.execute();

        assertThat(Files.readString(contract)).startsWith("# Plugin contract of the plugin, generated from ");
    }
}
