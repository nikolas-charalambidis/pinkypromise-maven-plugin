/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import dev.nichar.pinkypromise.contract.Kind;
import java.util.Locale;

/**
 * One difference between the baseline and the current contract.
 *
 * @param kind the kind of the changed entry
 * @param name the name of the entry, e.g. {@code scan.failOnError}
 * @param key the changed attribute, or {@code null} when the whole entry was added or removed
 * @param oldValue the baseline value (or contract line), or {@code null} when added
 * @param newValue the current value (or contract line), or {@code null} when removed
 * @param level the level the change needs
 * @param reason why the change needs that level
 * @param justification the justification of a matching ignore, or {@code null} when the change counts
 */
public record Change(Kind kind, String name, String key, String oldValue, String newValue, Level level,
        String reason, String justification) {

    /** The key of a behavior change declared by the author, which the descriptor cannot show. */
    public static final String BEHAVIOR = "behavior";

    /**
     * Tells whether an ignore accepts this change, so it does not count for the needed level.
     *
     * @return {@code true} when ignored
     */
    public boolean ignored() {
        return justification != null;
    }

    /**
     * Returns the level this change contributes: its own level, or none when it is ignored.
     *
     * @return the effective level
     */
    public Level effectiveLevel() {
        return ignored() ? Level.NONE : level;
    }

    /**
     * Returns this change accepted by an ignore.
     *
     * @param why the justification of the ignore
     * @return the ignored change
     */
    public Change ignore(String why) {
        return new Change(kind, name, key, oldValue, newValue, level, reason, why);
    }

    /**
     * Returns a one-line description, e.g. {@code param scan.skip: default changed from false to true}.
     *
     * @return the description
     */
    public String describe() {
        String subject = kind.keyword() + " " + name;
        if (key == null) {
            return subject + ": " + (oldValue == null ? "added" : "removed");
        }
        if (BEHAVIOR.equals(key)) {
            return subject + ": behavior changed: " + newValue;
        }
        if (oldValue == null) {
            return String.format(Locale.ROOT, "%s: %s=%s added", subject, key, newValue);
        }
        if (newValue == null) {
            return String.format(Locale.ROOT, "%s: %s=%s removed", subject, key, oldValue);
        }
        return String.format(Locale.ROOT, "%s: %s changed from %s to %s", subject, key, oldValue, newValue);
    }
}
