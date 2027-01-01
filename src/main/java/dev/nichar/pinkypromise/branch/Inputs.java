/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The inputs of the branch rules: the base branch, the source branch and the milestone, each with where it came from.
 *
 * @param baseBranch the base branch, or {@code null} when there is none
 * @param baseBranchSource where the base branch came from, e.g. {@code GITHUB_BASE_REF}, or why there is none
 * @param sourceBranch the source branch of a pull request, or {@code null} when there is none, e.g. on a push
 * @param sourceBranchSource where the source branch came from, e.g. {@code GITHUB_HEAD_REF}, or {@code null}
 * @param milestone reads the milestone, at most once and only when a rule needs it; returns {@code null} when there
 * is none
 * @param milestoneSource where the milestone comes from, e.g. {@code pinkypromise.milestone}
 */
public record Inputs(String baseBranch,
        String baseBranchSource,
        String sourceBranch,
        String sourceBranchSource,
        Supplier<String> milestone,
        String milestoneSource) {

    /** The prefix of the log lines. */
    static final String PREFIX = "Branch rules: ";

    /** The source of an explicit base branch. */
    private static final String BASE_BRANCH_PROPERTY = "pinkypromise.baseBranch";

    /** The source of an explicit source branch. */
    private static final String SOURCE_BRANCH_PROPERTY = "pinkypromise.sourceBranch";

    /** The source of an explicit milestone. */
    private static final String MILESTONE_PROPERTY = "pinkypromise.milestone";

    /**
     * Returns the inputs: the explicit values, completed from the CI's environment.
     *
     * @param baseBranch the explicit base branch, or {@code null}
     * @param sourceBranch the explicit source branch, or {@code null}
     * @param milestone the explicit milestone, or {@code null}
     * @param ci the CI to read when a value is not set ({@code github}, ..., or {@code auto}), or {@code null}
     * @param environment reads an environment variable
     * @param warn receives a warning, e.g. when the milestone cannot be read
     * @return the inputs, possibly without a base branch
     * @throws IllegalArgumentException when the CI is unknown
     */
    public static Inputs resolve(String baseBranch,
                                 String sourceBranch,
                                 String milestone,
                                 String ci,
                                 UnaryOperator<String> environment,
                                 Consumer<String> warn) {
        Inputs fromCi = fromCi(ci, environment, warn);
        Inputs base = isBlank(baseBranch) ? fromCi : of(baseBranch.strip(), BASE_BRANCH_PROPERTY);
        Inputs source = isBlank(sourceBranch) ? fromCi
            : fromCi.withSourceBranch(sourceBranch, SOURCE_BRANCH_PROPERTY);
        return isBlank(milestone)
            ? new Inputs(base.baseBranch, base.baseBranchSource, source.sourceBranch, source.sourceBranchSource,
                fromCi.milestone, fromCi.milestoneSource)
            : new Inputs(base.baseBranch, base.baseBranchSource, source.sourceBranch, source.sourceBranchSource,
                () -> milestone, MILESTONE_PROPERTY);
    }

    private static Inputs fromCi(String ci, UnaryOperator<String> environment, Consumer<String> warn) {
        if (isBlank(ci)) {
            return none("neither " + BASE_BRANCH_PROPERTY + " nor pinkypromise.ci is set");
        }
        Optional<Ci> detected = Ci.of(ci, environment);
        if (detected.isEmpty()) {
            return none("ci=auto detects no CI (none of " + Ci.markers() + " is set)");
        }
        Inputs inputs = detected.get().read(environment, warn);
        return Ci.AUTO.equals(ci.strip().toLowerCase(Locale.ROOT)) && inputs.baseBranch != null
            ? new Inputs(inputs.baseBranch, inputs.baseBranchSource + ", " + detected.get() + " detected",
                inputs.sourceBranch, inputs.sourceBranchSource, inputs.milestone, inputs.milestoneSource)
            : inputs;
    }

    /**
     * Returns the inputs of a base branch without a milestone.
     *
     * @param baseBranch the base branch, or {@code null} or blank when it is not set
     * @param source where it came from, e.g. {@code CI_COMMIT_BRANCH}
     * @return the inputs
     */
    static Inputs of(String baseBranch, String source) {
        return of(baseBranch, source, () -> null, null);
    }

    /**
     * Returns the inputs of a base branch and a milestone.
     *
     * @param baseBranch the base branch, or {@code null} or blank when it is not set
     * @param source where it came from, e.g. {@code GITHUB_BASE_REF}
     * @param milestone reads the milestone
     * @param milestoneSource where the milestone comes from
     * @return the inputs
     */
    static Inputs of(String baseBranch, String source, Supplier<String> milestone, String milestoneSource) {
        return isBlank(baseBranch) ? none(source + " is not set")
            : new Inputs(baseBranch.strip(), source, null, null, milestone, milestoneSource);
    }

    /**
     * Returns these inputs with a source branch.
     *
     * @param branch the source branch, or {@code null} or blank when there is none
     * @param source where it came from, e.g. {@code GITHUB_HEAD_REF}
     * @return the inputs, without a source branch when it is blank
     */
    Inputs withSourceBranch(String branch, String source) {
        return isBlank(branch) ? new Inputs(baseBranch, baseBranchSource, null, null, milestone, milestoneSource)
            : new Inputs(baseBranch, baseBranchSource, branch.strip(), source, milestone, milestoneSource);
    }

    /**
     * Returns inputs without a base branch.
     *
     * @param reason why there is none, e.g. {@code GitHub push of the tag v1.0.0}
     * @return the inputs
     */
    static Inputs none(String reason) {
        return new Inputs(null, reason, null, null, () -> null, null);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
