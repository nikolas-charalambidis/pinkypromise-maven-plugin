/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.Locale;

/**
 * Kind of a contract entry: the plugin itself, one of its goals, or an editable parameter of a goal.
 */
public enum Kind {
    PLUGIN, GOAL, PARAM;

    /**
     * Returns the keyword of this kind in the contract file.
     *
     * @return the lower-case keyword, e.g. {@code param}
     */
    public String keyword() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the kind of a contract file keyword.
     *
     * @param keyword the keyword, e.g. {@code goal}
     * @return the kind
     * @throws IllegalArgumentException when the keyword is unknown
     */
    public static Kind ofKeyword(String keyword) {
        for (Kind kind : values()) {
            if (kind.keyword().equals(keyword)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown contract entry kind: " + keyword);
    }
}
