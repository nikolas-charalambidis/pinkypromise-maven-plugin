/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;

/**
 * Reads a contract from a file given to a goal: a plugin JAR, a {@code plugin.xml} or a contract file.
 */
final class ContractFiles {

    private ContractFiles() {
    }

    /**
     * Reads the contract of a file, by its name ({@link DescriptorReader#readAny}): a {@code .jar} is read from its
     * embedded contract when it has one, otherwise from its {@code META-INF/maven/plugin.xml}; a {@code .xml} is a
     * plugin descriptor; any other file is a contract file. Logs where the contract was read from.
     *
     * @param log the Mojo's log
     * @param role what the file is, e.g. {@code Baseline}
     * @param file the file
     * @return the contract
     * @throws MojoExecutionException when the file is missing or cannot be read
     */
    static Contract read(Log log, String role, File file) throws MojoExecutionException {
        String what = role.toLowerCase(Locale.ROOT);
        if (!file.isFile()) {
            throw new MojoExecutionException("No " + what + " contract at " + file);
        }
        try {
            log.info(role + " contract: " + DescriptorReader.source(file.toPath()) + ".");
            return DescriptorReader.readAny(file.toPath());
        } catch (IOException | IllegalArgumentException e) {
            throw new MojoExecutionException("Cannot read the " + what + " contract " + file + ": " + e.getMessage(),
                e);
        }
    }
}
