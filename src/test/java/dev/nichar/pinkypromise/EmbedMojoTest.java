/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static dev.nichar.pinkypromise.MojoHarness.set;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.contract.ClassReader;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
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
            + "not edit.\n" + ClassReader.SCHEMA.format() + MojoHarness.CONTRACT);
        assertThat(harness.lines("info")).containsExactly("Contract embedded: " + embedded);
        Contract contract = ContractFormat.parse(Files.readString(embedded));
        assertThat(contract.schema()).isEqualTo(ClassReader.SCHEMA);
        assertThat(ContractFormat.format(contract)).isEqualTo(MojoHarness.CONTRACT);
    }

    @Test
    void embedsTheConstantsOfEnumParameters() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);
        set(mojo, "classpathElements", MojoHarness.testClasspath());

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("# keys param: alias type required property expression "
            + "default deprecated values\n", "param run.greeting type=dev.nichar.pinkypromise.contract.ScoringStrategy "
                + "required=false property=demo.greeting default=Hello values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC\n");
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void enumTypeThatCannotBeLoadedWarns() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR
            .replace("dev.nichar.pinkypromise.contract.ScoringStrategy", "com.example.MissingStrategy"));

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("param run.greeting type=com.example.MissingStrategy "
            + "required=false property=demo.greeting default=Hello\n");
        assertThat(harness.lines("warn")).singleElement().asString()
            .startsWith("Cannot load com.example.MissingStrategy, the type of run.greeting");
    }

    @Test
    void jdkEnumIsLeftOutWithoutAWarning() throws Exception {
        // The contract does not depend on the JDK that builds the plugin.
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR
            .replace("dev.nichar.pinkypromise.contract.ScoringStrategy", "java.util.concurrent.TimeUnit"));
        set(mojo, "classpathElements", MojoHarness.testClasspath());

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("param run.greeting type=java.util.concurrent.TimeUnit "
            + "required=false property=demo.greeting default=Hello\n");
        assertThat(harness.lines("warn")).isEmpty();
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
