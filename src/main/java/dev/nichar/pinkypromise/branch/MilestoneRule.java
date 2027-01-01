/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import java.util.Objects;

/**
 * A milestone rule, configured as {@code <milestone>} in the {@code <milestones>} of a {@code <branchRule>}: the
 * allowed level of a change whose milestone matches.
 *
 * <pre>
 * &lt;milestone&gt;
 *     &lt;pattern&gt;\d+\.\d+\.0&lt;/pattern&gt;
 *     &lt;allowedLevel&gt;minor&lt;/allowedLevel&gt;
 * &lt;/milestone&gt;
 * </pre>
 */
public class MilestoneRule {

    /** A regular expression the whole milestone must match, e.g. {@code \d+\.0\.0}. Mandatory. */
    private String pattern;

    /**
     * The allowed level when the milestone matches: {@code patch}, {@code minor} or {@code major}; it never lowers the
     * level of the branch rule. Mandatory.
     */
    private String allowedLevel;

    /**
     * Creates an empty milestone rule, for the Maven configuration.
     */
    public MilestoneRule() {
        // Filled by the Maven configurator.
    }

    /**
     * Creates a milestone rule.
     *
     * @param pattern the regular expression of the milestone
     * @param allowedLevel the allowed level
     */
    public MilestoneRule(String pattern, String allowedLevel) {
        this.pattern = pattern;
        this.allowedLevel = allowedLevel;
    }

    /**
     * Returns the regular expression of the milestone.
     *
     * @return e.g. {@code \d+\.0\.0}
     */
    public String getPattern() {
        return pattern;
    }

    /**
     * Returns the allowed level.
     *
     * @return e.g. {@code major}
     */
    public String getAllowedLevel() {
        return allowedLevel;
    }

    @Override
    public String toString() {
        return allowedLevel + " on milestone " + pattern;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MilestoneRule other && Objects.equals(pattern, other.pattern)
            && Objects.equals(allowedLevel, other.allowedLevel);
    }

    @Override
    public int hashCode() {
        return Objects.hash(pattern, allowedLevel);
    }
}
