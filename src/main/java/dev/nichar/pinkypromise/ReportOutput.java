/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.report.Report;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;

/**
 * Logs and writes a {@link Report}, the same for {@code check} and {@code compare}.
 */
final class ReportOutput {

    /** The file name of the Markdown report. */
    static final String MARKDOWN = "pinkypromise-report.md";

    /** The file name of the JSON report. */
    static final String JSON = "pinkypromise-report.json";

    private ReportOutput() {
    }

    /**
     * Logs the report: a summary line, the note on what was not compared, one line per change (an error when it needs
     * more than allowed), the verdict and the suggested next version when it is known.
     *
     * @param log the Mojo's log
     * @param report the report
     */
    static void log(Log log, Report report) {
        log.info("Plugin contract compared with " + report.baseline() + ": " + report.changes().size()
            + " change(s).");
        if (report.notComparableNote() != null) {
            log.info(report.notComparableNote());
        }
        List<String> lines = report.consoleLines();
        for (int i = 0; i < lines.size(); i++) {
            Change change = report.changes().get(i);
            if (report.exceeds(change)) {
                log.error(lines.get(i));
            } else {
                log.info(lines.get(i));
            }
        }
        if (report.violated()) {
            log.error(report.verdict());
        } else {
            log.info(report.verdict());
        }
        if (report.nextVersionNote() != null) {
            log.info(report.nextVersionNote());
        }
    }

    /**
     * Writes {@value #MARKDOWN} and {@value #JSON}, and appends the Markdown to the GitHub Actions job summary.
     *
     * @param report the report
     * @param directory where the reports are written; created when missing
     * @param summary the job summary file ({@code $GITHUB_STEP_SUMMARY}), or {@code null} or blank for none
     * @throws MojoExecutionException when a file cannot be written
     */
    static void write(Report report, Path directory, String summary) throws MojoExecutionException {
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(MARKDOWN), report.markdown(), StandardCharsets.UTF_8);
            Files.writeString(directory.resolve(JSON), report.json(), StandardCharsets.UTF_8);
            if (summary != null && !summary.isBlank()) {
                Files.writeString(Path.of(summary), report.markdown() + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot write the report: " + e.getMessage(), e);
        }
    }
}
