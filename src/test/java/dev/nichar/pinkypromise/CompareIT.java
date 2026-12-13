/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration tests of {@code compare} without a project: Maven runs in a directory with no {@code pom.xml}, as a
 * workflow runs the goal on two contract files. itf cannot do that, as it reads the {@code pom.xml} of the directory
 * it ran Maven in, so these tests start Maven themselves, on the Maven of {@code maven.home} (see
 * {@code its.maven.home}), with a local repository that has the plugin under test, copied from itf's
 * {@code target/itf-repo}.
 */
class CompareIT {

    /** The fixture files, filtered into the test classes. */
    private static final Path FIXTURES = Path.of("target/test-classes/dev/nichar/pinkypromise/CompareIT");

    /** The repository itf's {@code install} goal installed the plugin under test into. */
    private static final Path ITF_REPO = Path.of("target/itf-repo");

    /** The version of the plugin under test. */
    private static final String VERSION = System.getProperty("its.plugin.version", "0.0.0-SNAPSHOT");

    /** The working directory of a test. */
    @TempDir
    Path root;

    /** Where Maven runs: a directory without a {@code pom.xml}. */
    private Path dir;

    /** The local repository of the Maven runs. */
    private Path repository;

    @BeforeEach
    void setUp() throws IOException {
        dir = root.resolve("work");
        repository = root.resolve("repository");
        copy(FIXTURES, dir);
        copy(ITF_REPO, repository);
    }

    @Test
    void compare_reports_the_level_of_two_contract_files() throws Exception {
        Run run = compare("-Dpinkypromise.old=base/plugin-contract.txt", "-Dpinkypromise.new=pr/plugin-contract.txt");

        assertThat(run.exitCode()).as(run.log()).isZero();
        assertThat(run.lines()).contains("[INFO] Old contract: plugin-contract.txt.",
            "[INFO] Plugin contract compared with plugin-contract.txt: 2 change(s).",
            "[INFO] [minor] param greet.name: deprecated=true added (deprecated; plan its removal for the next major "
                + "release)",
            "[INFO] Needs: minor.");
        assertThat(dir.resolve("pom.xml")).doesNotExist();
        assertThat(Files.readString(dir.resolve("target/pinkypromise-report.json")))
            .contains("\"level\": \"minor\"", "\"allowed\": null", "\"violated\": false");
        assertThat(dir.resolve("target/pinkypromise-report.md")).content().contains("Needs: minor.");
    }

    @Test
    void compare_fails_above_the_allowed_level() throws Exception {
        Run run = compare("-Dpinkypromise.old=base/plugin-contract.txt", "-Dpinkypromise.new=pr/plugin-contract.txt",
            "-Dpinkypromise.allowedLevel=patch");

        assertThat(run.exitCode()).as(run.log()).isNotZero();
        assertThat(run.lines()).contains(
            "[ERROR] Needs a minor release, but the target version allows only patch changes.");
        assertThat(Files.readString(dir.resolve("target/pinkypromise-report.json")))
            .contains("\"allowed\": \"patch\"", "\"violated\": true");
    }

    @Test
    void compare_reads_a_plugin_jar() throws Exception {
        String name = "pinkypromise-maven-plugin-" + VERSION + ".jar";
        Path jar = ITF_REPO.resolve("dev/nichar/pinkypromise-maven-plugin/" + VERSION + "/" + name);
        Files.copy(jar, dir.resolve(name));
        Files.copy(Path.of("src/main/contract/plugin-contract.txt"), dir.resolve("plugin-contract.txt"));

        Run run = compare("-Dpinkypromise.old=" + name, "-Dpinkypromise.new=plugin-contract.txt",
            "-Dpinkypromise.allowedLevel=patch");

        assertThat(run.exitCode()).as(run.log()).isZero();
        assertThat(run.lines()).contains("[INFO] Old contract: META-INF/maven/plugin.xml in " + name + ".",
            "[INFO] Needs: none (allowed: patch).");
    }

    private Run compare(String... properties) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(mvn().toString(), "-B", "-ntp",
            "-Dmaven.repo.local=" + repository.toAbsolutePath(), "-Dpinkypromise.githubSummary=false"));
        command.addAll(List.of(properties));
        command.add("dev.nichar:pinkypromise-maven-plugin:" + VERSION + ":compare");
        Path log = root.resolve("mvn.log");
        Process process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true)
            .redirectOutput(log.toFile()).start();
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IllegalStateException("Maven did not finish: " + command);
        }
        return new Run(process.exitValue(), Files.readString(log, StandardCharsets.UTF_8));
    }

    /** Returns the {@code mvn} of {@code maven.home}, or the one on the {@code PATH}. */
    private static Path mvn() {
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
        String executable = windows ? "mvn.cmd" : "mvn";
        String home = System.getProperty("maven.home");
        return home == null || home.isBlank() ? Path.of(executable) : Path.of(home, "bin", executable);
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /**
     * The result of a Maven run.
     *
     * @param exitCode the exit code of Maven
     * @param log the output of Maven
     */
    private record Run(int exitCode, String log) {

        /** Returns the lines of the output. */
        List<String> lines() {
            return log.lines().toList();
        }
    }
}
