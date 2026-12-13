/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Kind of a contract entry: one of the built-in kinds ({@link #PLUGIN}, {@link #GOAL} and {@link #PARAM}, read from the
 * plugin descriptor, and {@link #PROPERTY}, a settable property of a parameter's type such as
 * {@code property scan.patterns.overrides}, which {@link ClassReader} reads from the plugin's classes), or an extra
 * section written by the plugin's build, such as {@code pattern} ({@link #section}).
 * The keyword of a kind is the first word of its contract lines.
 *
 * <p>
 * A section is a kind of its own even when a later pinkypromise adds a built-in kind with the same keyword: kinds
 * compare by keyword and by whether they are a section. Kinds sort built-ins first, in contract order, then sections
 * by name.
 * </p>
 *
 * @param keyword the keyword in the contract file, e.g. {@code param} or {@code pattern}
 * @param section {@code true} for an extra section, {@code false} for a built-in kind
 */
public record Kind(String keyword, boolean section) implements Comparable<Kind> {

    /** The keywords of the built-in kinds, in contract order. */
    private static final List<String> BUILT_IN = List.of("plugin", "goal", "param", "property");

    /**
     * A section name: lower-case letters and digits, starting with a letter, with single hyphens between them, e.g.
     * {@code pattern} or {@code report-field}. It is the file name of the section and the keyword of its lines.
     */
    private static final Pattern SECTION_NAME = Pattern.compile("[a-z][a-z0-9]*(?:-[a-z0-9]+)*");

    /** The plugin itself: its goal prefix and minimum Java and Maven versions. */
    public static final Kind PLUGIN = new Kind("plugin", false);

    /** A goal. */
    public static final Kind GOAL = new Kind("goal", false);

    /** An editable parameter of a goal. */
    public static final Kind PARAM = new Kind("param", false);

    /** A settable property of a parameter's type, at any depth. */
    public static final Kind PROPERTY = new Kind("property", false);

    /**
     * Creates a kind.
     *
     * @throws IllegalArgumentException when a built-in kind is unknown or a section name is invalid
     */
    public Kind {
        Objects.requireNonNull(keyword, "keyword");
        if (section) {
            if (!SECTION_NAME.matcher(keyword).matches()) {
                throw new IllegalArgumentException("Invalid section name '" + keyword + "': use lower-case letters "
                    + "and digits, starting with a letter, with single hyphens between them, e.g. report-field");
            }
            if (BUILT_IN.contains(keyword)) {
                throw new IllegalArgumentException("Invalid section name '" + keyword + "': " + BUILT_IN
                    + " are the built-in kinds");
            }
        } else if (!BUILT_IN.contains(keyword)) {
            throw new IllegalArgumentException("Unknown contract entry kind: " + keyword);
        }
    }

    /**
     * Returns the kind of an extra section.
     *
     * @param name the section name, e.g. {@code pattern}
     * @return the kind
     * @throws IllegalArgumentException when the name is invalid or the keyword of a built-in kind
     */
    public static Kind section(String name) {
        return new Kind(name, true);
    }

    /**
     * Returns the built-in kinds, in contract order.
     *
     * @return {@link #PLUGIN}, {@link #GOAL}, {@link #PARAM} and {@link #PROPERTY}
     */
    public static List<Kind> builtIns() {
        return List.of(PLUGIN, GOAL, PARAM, PROPERTY);
    }

    /**
     * Returns the built-in kind of a contract file keyword.
     *
     * @param keyword the keyword, e.g. {@code goal}
     * @return the kind
     * @throws IllegalArgumentException when the keyword is not a built-in kind
     */
    public static Kind ofKeyword(String keyword) {
        return new Kind(keyword, false);
    }

    /**
     * Tells whether a keyword is the keyword of a built-in kind.
     *
     * @param keyword the keyword
     * @return {@code true} for {@code plugin}, {@code goal}, {@code param} and {@code property}
     */
    public static boolean isBuiltIn(String keyword) {
        return BUILT_IN.contains(keyword);
    }

    @Override
    public int compareTo(Kind other) {
        if (section != other.section) {
            return section ? 1 : -1;
        }
        return section ? keyword.compareTo(other.keyword)
            : Integer.compare(BUILT_IN.indexOf(keyword), BUILT_IN.indexOf(other.keyword));
    }

    @Override
    public String toString() {
        return keyword;
    }
}
