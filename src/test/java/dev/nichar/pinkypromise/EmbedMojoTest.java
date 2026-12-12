/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static dev.nichar.pinkypromise.MojoHarness.set;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.Schema;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EmbedMojoTest {

    @TempDir
    Path dir;

    private final MojoHarness harness = new MojoHarness();

    private EmbedMojo mojo;

    private Path embedded;

    @BeforeEach
    void setUp() throws IOException {
        mojo = harness.prepare(new EmbedMojo(), dir.resolve("plugin.xml"));
        set(mojo, "outputDirectory", dir.resolve("classes").toFile());
        embedded = dir.resolve("classes/META-INF/pinkypromise/plugin-contract.txt");
    }

    @Test
    void embedsTheContractWithItsSchema() throws Exception {
        mojo.execute();

        assertThat(embedded).hasContent("# Plugin contract of demo-maven-plugin, embedded by pinkypromise:embed. Do "
            + "not edit.\n" + Schema.DESCRIPTOR.format() + MojoHarness.CONTRACT);
        assertThat(harness.lines("info")).containsExactly("Contract embedded: " + embedded);
        Contract contract = ContractFormat.parse(Files.readString(embedded));
        assertThat(contract.schema()).isEqualTo(Schema.DESCRIPTOR);
        assertThat(ContractFormat.format(contract)).isEqualTo(MojoHarness.CONTRACT);
    }

    @Test
    void overwritesAnEarlierContract() throws Exception {
        Files.createDirectories(embedded.getParent());
        Files.writeString(embedded, "plugin old\n");

        mojo.execute();

        assertThat(Files.readString(embedded)).endsWith(MojoHarness.CONTRACT);
    }

    @Test
    void unwritableContractIsAnError() throws IOException {
        Files.writeString(dir.resolve("classes"), "a file, not a directory");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot write ");
    }

    @Test
    void runsWithoutProject() throws Exception {
        mojo.project = null;

        mojo.execute();

        assertThat(Files.readString(embedded)).startsWith("# Plugin contract of the plugin, embedded by ");
    }

    @Test
    void skipSkips() throws Exception {
        mojo.skip = true;

        mojo.execute();

        assertThat(embedded).doesNotExist();
        assertThat(harness.lines("info")).containsExactly("Skipped.");
    }
}
