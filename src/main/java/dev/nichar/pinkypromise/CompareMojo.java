/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.ContractComparator;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.report.Report;
import java.io.File;
import java.util.List;
import java.util.function.UnaryOperator;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Compares two contracts given as files, without a project or a build: each a contract file, a {@code plugin.xml} or a
 * plugin JAR. Writes the same reports as {@code pinkypromise:check}, with the level the change needs.
 *
 * <p>
 * Meant for workflows that must not build the code they look at, such as a {@code pull_request_target} workflow that
 * labels a pull request from a fork by the change of its committed contract file. By default the goal only reports;
 * with {@code allowedLevel} it fails when the change needs more. {@code <ignore>} and {@code <behaviorChange>} are
 * configured in the POM of the plugin, which this goal does not read, so every change counts.
 * </p>
 */
@Mojo(name = "compare", requiresProject = false, threadSafe = true)
public class CompareMojo extends AbstractMojo {

    /** Environment variable of the GitHub Actions job summary file. */
    private static final String GITHUB_STEP_SUMMARY = "GITHUB_STEP_SUMMARY";

    /**
     * The old contract, e.g. of the base branch or the last release: a contract file written by
     * {@code pinkypromise:dump}, a {@code plugin.xml}, or a plugin JAR (its embedded contract when it has one,
     * otherwise its {@code META-INF/maven/plugin.xml}).
     */
    @Parameter(property = "pinkypromise.old", required = true)
    private File oldContract;

    /** The new contract, e.g. of a pull request: a contract file, a {@code plugin.xml} or a plugin JAR. */
    @Parameter(property = "pinkypromise.new", required = true)
    private File newContract;

    /**
     * The highest allowed level ({@code patch}, {@code minor} or {@code major}). Not set: the goal only reports the
     * level the change needs and never fails.
     */
    @Parameter(property = "pinkypromise.allowedLevel")
    private String allowedLevel;

    /** With {@code allowedLevel}: fails the build when the change needs more; otherwise only warns. */
    @Parameter(property = "pinkypromise.failOnViolation", defaultValue = "true")
    private boolean failOnViolation;

    /**
     * Where {@code pinkypromise-report.md} and {@code pinkypromise-report.json} are written: {@code target} in the
     * directory Maven runs in.
     */
    @Parameter(property = "pinkypromise.outputDirectory", defaultValue = "${session.executionRootDirectory}/target")
    private File outputDirectory;

    /** Appends the Markdown report to {@code $GITHUB_STEP_SUMMARY} when that variable is set. */
    @Parameter(property = "pinkypromise.githubSummary", defaultValue = "true")
    private boolean githubSummary;

    /** Skips the goal. */
    @Parameter(property = "pinkypromise.skip", defaultValue = "false")
    private boolean skip;

    /** Reads an environment variable; replaced in tests. */
    UnaryOperator<String> environment = System::getenv;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("Skipped.");
            return;
        }
        Level allowed;
        try {
            allowed = allowedLevel == null || allowedLevel.isBlank() ? null : Level.parse(allowedLevel);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        Contract old = ContractFiles.read(getLog(), "Old", oldContract);
        Contract current = ContractFiles.read(getLog(), "New", newContract);
        List<Change> changes = ContractComparator.compare(old, current, List.of());

        Report report = new Report(oldContract.getName(), changes, allowed,
            ContractComparator.notComparable(old, current));
        ReportOutput.log(getLog(), report);
        ReportOutput.write(report, outputDirectory.toPath(), githubSummary ? environment.apply(GITHUB_STEP_SUMMARY)
            : null);
        getLog().info("Reports written to " + outputDirectory + ".");

        if (report.violated()) {
            String message = "Plugin contract: " + report.verdict();
            if (failOnViolation) {
                throw new MojoFailureException(message);
            }
            getLog().warn(message);
        }
    }
}
