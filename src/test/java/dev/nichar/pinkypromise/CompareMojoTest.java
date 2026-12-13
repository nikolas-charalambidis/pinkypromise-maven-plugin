/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static dev.nichar.pinkypromise.MojoHarness.set;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.contract.DescriptorReader;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompareMojoTest {

    /** The contract before {@code run.greeting} was added: adding it is minor. */
    private static final String WITHOUT_GREETING = """
                                                   plugin demo-maven-plugin goalPrefix=demo
                                                   goal run
                                                   param run.name type=java.lang.String required=false property=demo.name default=World
                                                   """;

    @TempDir
    Path dir;

    private final MojoHarness harness = new MojoHarness();

    /** The environment the Mojo sees instead of the real one. */
    private final Map<String, String> environment = new HashMap<>();

    private CompareMojo mojo;

    @BeforeEach
    void setUp() {
        mojo = new CompareMojo();
        mojo.setLog(harness.log());
        mojo.environment = environment::get;
        set(mojo, "outputDirectory", dir.resolve("out").toFile());
        set(mojo, "failOnViolation", true);
        set(mojo, "githubSummary", true);
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
    }

    private Path jar(String name, Map<String, String> entries) throws IOException {
        Path jar = dir.resolve(name);
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return jar;
    }

    private void inputs(Path old, Path current) {
        set(mojo, "oldContract", old.toFile());
        set(mojo, "newContract", current.toFile());
    }

    private String report(String extension) throws IOException {
        return Files.readString(dir.resolve("out/pinkypromise-report." + extension));
    }

    @Test
    void reportsTheLevelOfTwoContractFiles() throws Exception {
        inputs(write("old.txt", WITHOUT_GREETING), write("new.txt", MojoHarness.CONTRACT));

        mojo.execute();

        assertThat(harness.lines("info")).contains("Old contract: old.txt.", "New contract: new.txt.",
            "Plugin contract compared with old.txt: 1 change(s).", "[minor] param run.greeting: added (new param)",
            "Needs: minor.", "Reports written to " + dir.resolve("out") + ".");
        assertThat(harness.lines("error")).isEmpty();
        assertThat(report("json")).contains("\"baseline\": \"old.txt\"", "\"level\": \"minor\"",
            "\"allowed\": null", "\"violated\": false");
        assertThat(report("md")).contains("compared with old.txt.", "Needs: minor.");
    }

    @Test
    void neverFailsWithoutAnAllowedLevel() throws Exception {
        inputs(write("old.txt", MojoHarness.CONTRACT), write("new.txt", WITHOUT_GREETING));

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "[major] param run.greeting: removed (removed; builds that use it fail)", "Needs: major.");
        assertThat(report("json")).contains("\"level\": \"major\"", "\"violated\": false");
    }

    @Test
    void readsAPluginXmlAndAPluginJar() throws Exception {
        Path descriptor = write("plugin.xml", MojoHarness.DESCRIPTOR);
        Path jar = jar("demo-1.1.0.jar", Map.of(DescriptorReader.DESCRIPTOR_PATH, MojoHarness.DESCRIPTOR));
        inputs(descriptor, jar);

        mojo.execute();

        assertThat(harness.lines("info")).contains("Old contract: plugin.xml.",
            "New contract: META-INF/maven/plugin.xml in demo-1.1.0.jar.", "Needs: none.");
    }

    @Test
    void prefersTheEmbeddedContractOfAJar() throws Exception {
        String embedded = "# keys plugin: goalPrefix\n# keys goal:\n"
            + "# keys param: type required property default deprecated values\n"
            + MojoHarness.CONTRACT.replace("default=World", "default=Everyone");
        Path jar = jar("demo-1.1.0.jar", Map.of(DescriptorReader.DESCRIPTOR_PATH, MojoHarness.DESCRIPTOR,
            DescriptorReader.EMBEDDED_PATH, embedded));
        inputs(write("plugin.xml", MojoHarness.DESCRIPTOR), jar);

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "New contract: META-INF/pinkypromise/plugin-contract.txt in demo-1.1.0.jar.", "Needs: major.");
    }

    @Test
    void failsWhenTheAllowedLevelIsExceeded() throws IOException {
        inputs(write("old.txt", MojoHarness.CONTRACT), write("new.txt", WITHOUT_GREETING));
        set(mojo, "allowedLevel", "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessage("Plugin contract: Needs a major release, but the target version allows only minor changes.");
        assertThat(harness.lines("error")).contains(
            "[major] param run.greeting: removed (removed; builds that use it fail)");
        assertThat(report("json")).contains("\"allowed\": \"minor\"", "\"violated\": true");
    }

    @Test
    void onlyWarnsWithoutFailOnViolation() throws Exception {
        inputs(write("old.txt", MojoHarness.CONTRACT), write("new.txt", WITHOUT_GREETING));
        set(mojo, "allowedLevel", "patch");
        set(mojo, "failOnViolation", false);

        mojo.execute();

        assertThat(harness.lines("warn")).containsExactly(
            "Plugin contract: Needs a major release, but the target version allows only patch changes.");
    }

    @Test
    void passesWithinTheAllowedLevel() throws Exception {
        inputs(write("old.txt", WITHOUT_GREETING), write("new.txt", MojoHarness.CONTRACT));
        set(mojo, "allowedLevel", "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Needs: minor (allowed: minor).");
    }

    @Test
    void invalidAllowedLevelIsAnError() throws IOException {
        inputs(write("old.txt", WITHOUT_GREETING), write("new.txt", MojoHarness.CONTRACT));
        set(mojo, "allowedLevel", "huge");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("Unknown level 'huge'; use patch, minor or major");
    }

    @Test
    void missingInputIsAnError() throws IOException {
        inputs(dir.resolve("missing.txt"), write("new.txt", MojoHarness.CONTRACT));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("No old contract at " + dir.resolve("missing.txt"));
    }

    @Test
    void unreadableInputIsAnError() throws IOException {
        inputs(write("old.txt", WITHOUT_GREETING), write("new.txt", "not a contract\n"));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot read the new contract " + dir.resolve("new.txt") + ": ");
    }

    @Test
    void appendsToTheGitHubSummary() throws Exception {
        Path summary = write("summary.md", "");
        environment.put("GITHUB_STEP_SUMMARY", summary.toString());
        inputs(write("old.txt", WITHOUT_GREETING), write("new.txt", MojoHarness.CONTRACT));

        mojo.execute();

        assertThat(Files.readString(summary)).contains("## Plugin contract", "Needs: minor.");
    }

    @Test
    void skips() throws Exception {
        set(mojo, "skip", true);

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Skipped.");
        assertThat(dir.resolve("out")).doesNotExist();
    }
}
