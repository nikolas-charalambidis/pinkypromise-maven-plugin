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
import java.util.List;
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
    void typeOutsideTheClassPathIsLeftOutWithoutAWarning() throws Exception {
        // Without class path elements, the enum is only reachable through the fallback to Maven's class loader.
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("param run.greeting type=dev.nichar.pinkypromise.contract."
            + "ScoringStrategy required=false property=demo.greeting default=Hello\n");
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void embedsThePropertiesOfAListParameterFromItsMojoField() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.DESCRIPTOR
            .replace("<goal>run</goal>", "<goal>run</goal><implementation>dev.nichar.pinkypromise.contract."
                + "PropertyFixtures$ScanMojo</implementation>")
            .replace("<name>greeting</name><type>java.lang.String</type>",
                "<name>customPatterns</name><type>java.util.List</type>"));
        set(mojo, "classpathElements", MojoHarness.testClasspath());

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("# keys property: type values default\n",
            "param run.customPatterns type=java.util.List required=false\n"
                + "property run.customPatterns.alternatives type=dev.nichar.pinkypromise.contract.PropertyFixtures"
                + "$CustomPattern[]\n",
            "property run.customPatterns.strategy type=dev.nichar.pinkypromise.contract.ScoringStrategy "
                + "values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC\n");
        assertThat(harness.lines("warn")).isEmpty();
    }

    /** The class a converter reads {@code run.greeting} into, in the test fixtures. */
    private static final String CONFIGURATION = "dev.nichar.pinkypromise.contract.ConverterFixtures"
        + "$PatternsConverter$Configuration";

    @Test
    void embedsThePropertiesOfTheTypeAParameterIsMappedTo() throws Exception {
        set(mojo, "classpathElements", MojoHarness.testClasspath());
        set(mojo, "configurationTypes", List.of(new ConfigurationType("run.greeting", CONFIGURATION)));

        mojo.execute();

        assertThat(Files.readString(embedded)).contains("param run.greeting type=java.lang.String required=false "
            + "property=demo.greeting default=Hello\n"
            + "property run.greeting.disabledPatterns type=java.util.Set\n"
            + "property run.greeting.minLength type=int default=8\n"
            + "property run.greeting.overrides type=java.util.List\n"
            + "property run.greeting.overrides.multiLine type=boolean default=false\n",
            "param run.name type=java.lang.String required=false property=demo.name default=World\n");
        assertThat(Files.readString(embedded)).doesNotContain("property run.name.");
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void mappingOfAnUnknownParameterIsAnError() {
        set(mojo, "classpathElements", MojoHarness.testClasspath());
        set(mojo, "configurationTypes", List.of(new ConfigurationType("run.greetings", CONFIGURATION)));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("The <configurationType> of 'run.greetings' names no editable parameter of this plugin; use "
                + "goal.parameter, e.g. run.greeting");
        assertThat(embedded).doesNotExist();
    }

    @Test
    void mappingToATypeThatCannotBeLoadedIsAnError() {
        set(mojo, "configurationTypes", List.of(new ConfigurationType("run.greeting", "com.example.Missing")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot load com.example.Missing, the <configurationType> of 'run.greeting'");
    }

    @Test
    void mappingToATypeOutsideTheClassPathIsAnError() {
        // Without class path elements, the type is only reachable through the fallback to Maven's class loader.
        set(mojo, "configurationTypes", List.of(new ConfigurationType("run.greeting", CONFIGURATION)));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("The <configurationType> " + CONFIGURATION + " of 'run.greeting' is not a class of the plugin "
                + "or its runtime dependencies");
    }

    @Test
    void parameterMappedTwiceIsAnError() {
        set(mojo, "configurationTypes", List.of(new ConfigurationType("run.greeting", CONFIGURATION),
            new ConfigurationType("run.greeting", "a.B")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("The parameter 'run.greeting' has more than one <configurationType>; keep one");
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
