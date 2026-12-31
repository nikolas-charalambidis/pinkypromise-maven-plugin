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
import java.util.ArrayList;
import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;

/**
 * Writes the full contract of the plugin to {@code META-INF/pinkypromise/plugin-contract.txt} in the build output, so
 * it is packaged into the plugin JAR. {@code pinkypromise:check} reads it from a baseline JAR instead of the plugin
 * descriptor, and so also compares the contract parts that only pinkypromise knows. The lines are the ones
 * {@code pinkypromise:dump} writes, plus the parts that need the plugin's classes: the constants of enum parameters and
 * the settable properties of parameter types; comment lines declare which kinds and keys the contract can carry.
 */
@Mojo(name = "embed", defaultPhase = LifecyclePhase.PROCESS_CLASSES, threadSafe = true, requiresDependencyResolution = ResolutionScope.RUNTIME)
public class EmbedMojo extends AbstractContractMojo {

    /** The build output directory, which is packaged into the JAR. */
    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true, required = true)
    private File outputDirectory;

    /**
     * The project's classes and runtime dependencies, to read the constants of enum parameters and the properties of
     * parameter types.
     */
    @Parameter(defaultValue = "${project.runtimeClasspathElements}", readonly = true, required = true)
    private List<String> classpathElements = List.of();

    /**
     * The types that custom converters read parameters into, when they differ from the declared parameter types. The
     * properties of a mapped parameter, with their constants and defaults, are read from its {@code type} instead of
     * the declared one; the parameter line keeps its declared type. Each has a {@code parameter}
     * ({@code goal.parameter}, an editable parameter of the plugin) and a {@code type} (a class of the plugin or its
     * runtime dependencies, a nested class as {@code Outer$Inner} or {@code Outer.Inner}).
     */
    @Parameter
    private List<ConfigurationType> configurationTypes = new ArrayList<>();

    @Override
    protected void run() throws MojoExecutionException {
        Contract contract = currentContract(classpathElements, configurationTypes);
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
