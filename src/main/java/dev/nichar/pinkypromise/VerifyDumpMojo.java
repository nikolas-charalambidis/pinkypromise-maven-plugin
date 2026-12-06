/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.Entry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * Fails when the committed contract file differs from the built plugin descriptor, so a contract change cannot be
 * merged without updating the file. Comments in the file are ignored.
 */
@Mojo(name = "verify-dump", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class VerifyDumpMojo extends AbstractDumpMojo {

    @Override
    protected void run() throws MojoExecutionException, MojoFailureException {
        if (!contractFile.isFile()) {
            throw new MojoFailureException("No contract file at " + contractFile
                + "; create it with: mvn process-classes pinkypromise:dump");
        }
        Contract committed;
        try {
            committed = ContractFormat.parse(Files.readString(contractFile.toPath(), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException e) {
            throw new MojoExecutionException("Cannot read " + contractFile + ": " + e.getMessage(), e);
        }

        List<String> diff = diff(committed, currentContract());
        if (diff.isEmpty()) {
            getLog().info("Contract file is up to date: " + contractFile);
            return;
        }
        getLog().error("Contract file is stale: " + contractFile);
        diff.forEach(getLog()::error);
        throw new MojoFailureException("The plugin contract changed; review the change and update "
            + contractFile.getName() + " with: mvn process-classes pinkypromise:dump");
    }

    /**
     * Returns the lines only in the committed file ({@code -}) and only in the built contract ({@code +}).
     *
     * @param committed the committed contract
     * @param current the built contract
     * @return the diff lines, empty when equal
     */
    static List<String> diff(Contract committed, Contract current) {
        Set<String> before = lines(committed);
        Set<String> after = lines(current);
        List<String> diff = new ArrayList<>();
        before.stream().filter(line -> !after.contains(line)).forEach(line -> diff.add("- " + line));
        after.stream().filter(line -> !before.contains(line)).forEach(line -> diff.add("+ " + line));
        return diff;
    }

    private static Set<String> lines(Contract contract) {
        Set<String> lines = new LinkedHashSet<>();
        for (Entry entry : contract.entries()) {
            lines.add(ContractFormat.format(entry));
        }
        return lines;
    }
}
