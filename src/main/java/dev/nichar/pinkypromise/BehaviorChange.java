/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.compare.Versions;
import dev.nichar.pinkypromise.contract.Kind;
import java.util.Locale;
import java.util.Objects;

/**
 * A behavior change declared by the plugin author, configured as {@code <behaviorChange>} in
 * {@code <behaviorChanges>}. The plugin descriptor cannot show that a goal or parameter behaves differently while its
 * declaration stays the same, so the author says so. The declaration counts as long as the baseline is older than
 * {@code since}, so it can stay in the POM after the release.
 *
 * <pre>
 * &lt;behaviorChange&gt;
 *     &lt;subject&gt;scan.failOnError&lt;/subject&gt;
 *     &lt;since&gt;2.0.0&lt;/since&gt;
 *     &lt;level&gt;major&lt;/level&gt;
 *     &lt;description&gt;Also fails on warnings (#456).&lt;/description&gt;
 * &lt;/behaviorChange&gt;
 * </pre>
 */
public class BehaviorChange {

    /** The changed entry: {@code plugin}, a goal ({@code scan}) or a parameter ({@code scan.failOnError}). */
    private String subject;

    /** The first version with the new behavior. Mandatory. */
    private String since;

    /** The level the change needs: {@code patch}, {@code minor} or {@code major}. */
    private String level = "major";

    /** What behaves differently. Mandatory. */
    private String description;

    /**
     * Creates an empty declaration, for the Maven configuration.
     */
    public BehaviorChange() {
        // Filled by the Maven configurator.
    }

    /**
     * Creates a declaration.
     *
     * @param subject the changed entry
     * @param since the first version with the new behavior
     * @param level the level the change needs
     * @param description what behaves differently
     */
    public BehaviorChange(String subject, String since, String level, String description) {
        this.subject = subject;
        this.since = since;
        this.level = level;
        this.description = description;
    }

    /**
     * Returns the subject.
     *
     * @return the changed entry
     */
    public String getSubject() {
        return subject;
    }

    /**
     * Checks that subject, since, level and description are set and valid.
     *
     * @throws IllegalArgumentException when one is missing or invalid
     */
    public void validate() {
        if (isBlank(subject)) {
            throw new IllegalArgumentException("A <behaviorChange> needs a <subject>");
        }
        String what = "The <behaviorChange> of '" + subject + "'";
        if (isBlank(since)) {
            throw new IllegalArgumentException(what + " needs <since>: the first version with the new behavior");
        }
        if (isBlank(description)) {
            throw new IllegalArgumentException(what + " needs a <description>: say what behaves differently");
        }
        if (isBlank(level) || parsedLevel() == Level.NONE) {
            throw new IllegalArgumentException(what + " needs a <level>: patch, minor or major");
        }
    }

    /**
     * Returns the change this declaration adds when compared with a baseline.
     *
     * @param baselineVersion the baseline version, or {@code null} when unknown (a local baseline file)
     * @return the change, or {@code null} when the baseline already has the new behavior
     */
    public Change toChange(String baselineVersion) {
        if (!isBlank(baselineVersion) && Versions.compare(since, baselineVersion) <= 0) {
            return null;
        }
        String name = subject.strip();
        return new Change(kind(name), name, Change.BEHAVIOR, null, description.strip(), parsedLevel(),
            String.format(Locale.ROOT, "declared behavior change since %s", since.strip()), null);
    }

    /** Returns the kind of a subject: {@code plugin}, {@code goal}, {@code goal.param} or {@code goal.param.a}. */
    private static Kind kind(String name) {
        if ("plugin".equals(name)) {
            return Kind.PLUGIN;
        }
        int dot = name.indexOf('.');
        if (dot < 0) {
            return Kind.GOAL;
        }
        return name.indexOf('.', dot + 1) < 0 ? Kind.PARAM : Kind.PROPERTY;
    }

    private Level parsedLevel() {
        return Level.parse(level);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    @Override
    public String toString() {
        return subject + " since " + since + " (" + level + "): " + description;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BehaviorChange other && Objects.equals(subject, other.subject)
            && Objects.equals(since, other.since) && Objects.equals(level, other.level)
            && Objects.equals(description, other.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subject, since, level, description);
    }
}
