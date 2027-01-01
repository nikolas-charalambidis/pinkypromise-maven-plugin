/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import java.util.Objects;

/**
 * A branch rule, configured as {@code <branchRule>} in {@code <branchRules>}: the baseline and the allowed level of a
 * change into a branch.
 *
 * <pre>
 * &lt;branchRule&gt;
 *     &lt;branch&gt;release/{X}.{Y}.x&lt;/branch&gt;
 *     &lt;baseline&gt;[{X}.{Y},{X}.{Y+1})&lt;/baseline&gt;
 *     &lt;allowedLevel&gt;patch&lt;/allowedLevel&gt;
 * &lt;/branchRule&gt;
 * </pre>
 *
 * <p>
 * A rule with {@code <skip>true</skip>} skips the check on the branches it matches, e.g. {@code dependabot/*}; it has
 * only a {@code branch}.
 * </p>
 */
public class BranchRule {

    /**
     * The base branch: {@code {X}}, {@code {Y}} and {@code {Z}} capture a version number (digits), {@code *} matches
     * any characters
     * including {@code /}, every other character is literal. Mandatory.
     */
    private String branch;

    /**
     * The baseline version or range, e.g. {@code [{X}.{Y},{X}.{Y+1})}: {@code {X}}, {@code {Y}}, {@code {Z}},
     * {@code {X+1}}, {@code {Y+1}} and {@code {Z+1}} are replaced by the numbers the branch captured. Mandatory, unless
     * the rule skips the check.
     */
    private String baseline;

    /** The allowed level: {@code patch}, {@code minor} or {@code major}. Mandatory, unless the rule skips the check. */
    private String allowedLevel;

    /** A regular expression of the milestone that raises the allowed level to {@code major}, e.g. {@code \d+\.0\.0}. */
    private String majorMilestone;

    /** Skips the check on the branches the rule matches; such a rule has no other element than {@code branch}. */
    private boolean skip;

    /**
     * Creates an empty rule, for the Maven configuration.
     */
    public BranchRule() {
        // Filled by the Maven configurator.
    }

    /**
     * Creates a rule.
     *
     * @param branch the base branch pattern
     * @param baseline the baseline template
     * @param allowedLevel the allowed level
     * @param majorMilestone the milestone pattern that allows {@code major}, or {@code null}
     */
    public BranchRule(String branch, String baseline, String allowedLevel, String majorMilestone) {
        this.branch = branch;
        this.baseline = baseline;
        this.allowedLevel = allowedLevel;
        this.majorMilestone = majorMilestone;
    }

    /**
     * Returns the branch pattern.
     *
     * @return e.g. {@code release/{X}.{Y}.x}
     */
    public String getBranch() {
        return branch;
    }

    /**
     * Returns the baseline template.
     *
     * @return e.g. {@code [{X}.{Y},{X}.{Y+1})}
     */
    public String getBaseline() {
        return baseline;
    }

    /**
     * Returns the allowed level.
     *
     * @return e.g. {@code patch}
     */
    public String getAllowedLevel() {
        return allowedLevel;
    }

    /**
     * Returns the milestone pattern that allows {@code major}.
     *
     * @return the regular expression, or {@code null}
     */
    public String getMajorMilestone() {
        return majorMilestone;
    }

    /**
     * Tells whether the rule skips the check.
     *
     * @return {@code true} to skip the check on the branches the rule matches
     */
    public boolean isSkip() {
        return skip;
    }

    /**
     * Sets whether the rule skips the check.
     *
     * @param skip {@code true} to skip the check on the branches the rule matches
     */
    public void setSkip(boolean skip) {
        this.skip = skip;
    }

    @Override
    public String toString() {
        if (skip) {
            return branch + ": skip";
        }
        return branch + ": " + baseline + ", " + allowedLevel + (majorMilestone == null ? ""
            : ", major on milestone " + majorMilestone);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BranchRule other && Objects.equals(branch, other.branch)
            && Objects.equals(baseline, other.baseline) && Objects.equals(allowedLevel, other.allowedLevel)
            && Objects.equals(majorMilestone, other.majorMilestone) && skip == other.skip;
    }

    @Override
    public int hashCode() {
        return Objects.hash(branch, baseline, allowedLevel, majorMilestone, skip);
    }
}
