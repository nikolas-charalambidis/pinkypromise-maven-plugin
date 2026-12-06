/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.contract.ContractFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * Writes the contract of the plugin as a human-readable file, one line per goal and parameter, to be committed. With
 * {@code pinkypromise:verify-dump}, every contract change shows up as a reviewed diff.
 */
@Mojo(name = "dump", defaultPhase = LifecyclePhase.PROCESS_CLASSES, threadSafe = true)
public class DumpMojo extends AbstractDumpMojo {

    @Override
    protected void run() throws MojoExecutionException {
        String content = contractHeader() + ContractFormat.format(currentContract());
        Path file = contractFile.toPath();
        try {
            if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(content)) {
                getLog().info("Contract unchanged: " + file);
                return;
            }
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot write " + file + ": " + e.getMessage(), e);
        }
        getLog().info("Contract written: " + file);
    }
}
