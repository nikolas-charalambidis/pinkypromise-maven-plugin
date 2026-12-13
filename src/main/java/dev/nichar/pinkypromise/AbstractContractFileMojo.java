/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import java.io.File;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Shared {@code contractFile} parameter of the goals that use the committed contract file: {@code check},
 * {@code dump} and {@code verify-dump}.
 */
abstract class AbstractContractFileMojo extends AbstractContractMojo {

    /**
     * The committed contract file, written by {@code pinkypromise:dump} and verified by
     * {@code pinkypromise:verify-dump}.
     * {@code pinkypromise:check} points its GitHub annotations at the changed lines of this file.
     */
    @Parameter(property = "pinkypromise.contractFile", defaultValue = "${project.basedir}/src/main/contract/plugin-contract.txt", required = true)
    protected File contractFile;
}
