/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.contract.ContractFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerifyDumpMojoTest {

    @TempDir
    Path dir;

    private final MojoHarness harness = new MojoHarness();

    private VerifyDumpMojo mojo;

    private Path contract;

    @BeforeEach
    void setUp() throws IOException {
        mojo = harness.prepare(new VerifyDumpMojo(), dir.resolve("plugin.xml"));
        contract = dir.resolve("plugin-contract.txt");
        mojo.contractFile = contract.toFile();
    }

    @Test
    void diffListsRemovedThenAddedLines() {
        var committed = ContractFormat.parse("# header\nplugin p\ngoal a phase=verify\ngoal b\n");
        var current = ContractFormat.parse("plugin p\ngoal a phase=package\ngoal b\n");

        assertThat(VerifyDumpMojo.diff(committed, current)).containsExactly("- goal a phase=verify",
            "+ goal a phase=package");
        assertThat(VerifyDumpMojo.diff(current, current)).isEmpty();
    }

    @Test
    void upToDateContractPasses() throws Exception {
        Files.writeString(contract, "# Comments do not count.\n" + MojoHarness.CONTRACT);

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Contract file is up to date: " + contract);
    }

    @Test
    void staleContractFails() throws IOException {
        Files.writeString(contract, MojoHarness.CONTRACT.replace("default=World", "default=Everyone"));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessage("The plugin contract changed; review the change and update plugin-contract.txt with: mvn "
                + "process-classes pinkypromise:dump");
        assertThat(harness.lines("error")).containsExactly("Contract file is stale: " + contract,
            "- param run.name type=java.lang.String required=false property=demo.name default=Everyone",
            "+ param run.name type=java.lang.String required=false property=demo.name default=World");
    }

    @Test
    void missingContractFails() {
        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessageStartingWith("No contract file at ")
            .hasMessageEndingWith("; create it with: mvn process-classes pinkypromise:dump");
    }

    @Test
    void malformedContractIsAnError() throws IOException {
        Files.writeString(contract, "plugin\n");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot read " + contract);
    }
}
