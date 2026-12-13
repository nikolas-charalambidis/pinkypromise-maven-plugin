/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.maven.plugin.AbstractMojo;

/**
 * Parameter types for {@link PropertyReaderTest}, modeled on facepalm-maven-plugin's {@code config} package.
 */
@SuppressWarnings({
    "unused", "PMD" })
final class PropertyFixtures {

    private PropertyFixtures() {
    }

    /** A Mojo with a list of beans as parameter, whose element type only its field has. */
    static class ScanMojo extends AbstractMojo {

        private List<CustomPattern> customPatterns;

        private List<?> anything;

        private List<String> names;

        @Override
        public void execute() {
            // Never run.
        }
    }

    /** The detection patterns: a list of beans, a set of strings, and state the plugin computes. */
    static class PatternConfig {

        /** Never a property. */
        static final String DEFAULT = "default";

        private List<CustomPattern> overrides;

        private Set<String> disabledPatterns;

        private transient List<CustomPattern> activePatterns;

        private final int revision = 1;

        public void setOverrides(final List<CustomPattern> overrides) {
            this.overrides = overrides;
        }
    }

    /** A named configuration, whose name subclasses inherit. */
    static class Named {

        protected String name;
    }

    /** A pattern, with an inherited field, a nested enum, a setter-only and an adder-only property. */
    static class CustomPattern extends Named {

        private String regex;

        private Integer risk;

        private boolean multiLine;

        private ScoringStrategy strategy;

        private File baseDir;

        private Map<String, CustomPattern> byName;

        private CustomPattern[] alternatives;

        public void setDescription(final String description) {
            // Setter only.
        }

        public void addTag(final String tag) {
            // Adder only.
        }

        public static void setGlobal(final String global) {
            // Static: never a property.
        }

        void setHidden(final String hidden) {
            // Not public: Maven does not call it.
        }
    }

    /** A tree: walking stops at the cycle. */
    static class Node {

        private String label;

        private List<Node> children;

        private Node parent;
    }

    /** A chain three levels deep. */
    static class First {

        private Second second;
    }

    /** The second level. */
    static class Second {

        private Third third;
    }

    /** The third level. */
    static class Third {

        private String leaf;
    }

    /** A bean with an enum whose constants cannot be read when its helper type is missing. */
    static class Broken {

        private BrokenEnum mode;
    }

    /** A bean whose properties cannot be read when the type of a field is missing. */
    static class Unreadable {

        private ScoringStrategy strategy;
    }

    /** Overloaded setters: the first parameter type by name wins, a setter wins over a field. */
    static class Overloads {

        private Integer size;

        public void setSize(final String size) {
            // Parsed.
        }

        public void setSize(final Long size) {
            // Boxed.
        }
    }
}
