/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import java.util.Locale;

/**
 * SemVer level a change needs, from none to major. The order of the constants is the order of the levels.
 */
public enum Level {
    NONE, PATCH, MINOR, MAJOR;

    /**
     * Returns the higher of two levels.
     *
     * @param other the other level
     * @return this or other, whichever is higher
     */
    public Level max(Level other) {
        return compareTo(other) >= 0 ? this : other;
    }

    /**
     * Tells whether this level is more than the allowed one.
     *
     * @param allowed the allowed level
     * @return {@code true} when this level exceeds it
     */
    public boolean exceeds(Level allowed) {
        return compareTo(allowed) > 0;
    }

    /**
     * Returns the lower-case name, as used in parameters and reports.
     *
     * @return e.g. {@code minor}
     */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses a level, case-insensitively.
     *
     * @param text e.g. {@code minor}
     * @return the level
     * @throws IllegalArgumentException when the text is no level
     */
    public static Level parse(String text) {
        try {
            return valueOf(text.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown level '" + text + "'; use patch, minor or major", e);
        }
    }
}
