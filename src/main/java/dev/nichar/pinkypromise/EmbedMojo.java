/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Writes the full contract of the plugin to {@code META-INF/pinkypromise/plugin-contract.txt} in the build output, so
 * it is packaged into the plugin JAR. {@code pinkypromise:check} reads it from a baseline JAR instead of the plugin
 * descriptor, and so also compares the contract parts that only pinkypromise knows. The lines are the ones
 * {@code pinkypromise:dump} writes; comment lines declare which keys the contract can carry.
 */
@Mojo(name = "embed", defaultPhase = LifecyclePhase.PROCESS_CLASSES, threadSafe = true)
public class EmbedMojo extends AbstractContractMojo {

    /** The build output directory, which is packaged into the JAR. */
    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true, required = true)
    private File outputDirectory;

    @Override
    protected void run() throws MojoExecutionException {
        Contract contract = currentContract();
        String artifactId = project != null ? project.getArtifactId() : "the plugin";
        String content = "# Plugin contract of " + artifactId + ", embedded by pinkypromise:embed. Do not edit.\n"
            + contract.schema().format() + ContractFormat.format(contract);
        Path file = outputDirectory.toPath().resolve(DescriptorReader.EMBEDDED_PATH);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot write " + file + ": " + e.getMessage(), e);
        }
        getLog().info("Contract embedded: " + file);
    }
}
