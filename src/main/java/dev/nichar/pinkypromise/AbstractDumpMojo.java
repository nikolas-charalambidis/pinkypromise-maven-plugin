/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

/**
 * Shared code of the goals that write or verify the committed contract file.
 */
abstract class AbstractDumpMojo extends AbstractContractFileMojo {

    /**
     * Returns the header of the contract file.
     *
     * @return comment lines, each ending with a line feed
     */
    protected String contractHeader() {
        String artifactId = project != null ? project.getArtifactId() : "the plugin";
        return "# Plugin contract of " + artifactId + ", generated from META-INF/maven/plugin.xml. Do not edit.\n"
            + "# Regenerate with: mvn process-classes pinkypromise:dump\n";
    }
}
