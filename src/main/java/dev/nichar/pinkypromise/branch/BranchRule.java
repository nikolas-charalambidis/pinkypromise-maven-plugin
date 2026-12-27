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
 */
public class BranchRule {

    /**
     * The base branch: {@code {X}} and {@code {Y}} capture a version number (digits), {@code *} matches any characters
     * including {@code /}, every other character is literal. Mandatory.
     */
    private String branch;

    /**
     * The baseline version or range, e.g. {@code [{X}.{Y},{X}.{Y+1})}: {@code {X}}, {@code {Y}}, {@code {X+1}} and
     * {@code {Y+1}} are replaced by the numbers the branch captured. Mandatory.
     */
    private String baseline;

    /** The allowed level: {@code patch}, {@code minor} or {@code major}. Mandatory. */
    private String allowedLevel;

    /** A regular expression of the milestone that raises the allowed level to {@code major}, e.g. {@code \d+\.0\.0}. */
    private String majorMilestone;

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

    @Override
    public String toString() {
        return branch + ": " + baseline + ", " + allowedLevel + (majorMilestone == null ? ""
            : ", major on milestone " + majorMilestone);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BranchRule other && Objects.equals(branch, other.branch)
            && Objects.equals(baseline, other.baseline) && Objects.equals(allowedLevel, other.allowedLevel)
            && Objects.equals(majorMilestone, other.majorMilestone);
    }

    @Override
    public int hashCode() {
        return Objects.hash(branch, baseline, allowedLevel, majorMilestone);
    }
}
