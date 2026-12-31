/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.List;
import java.util.Set;

/**
 * Types for the mapped parameters of {@link ClassReaderTest}, modeled on facepalm-maven-plugin's
 * {@code PatternConfigConverter}: the declared parameter type holds what the converter builds, with final fields only,
 * and the converter reads the POM into a nested class.
 */
@SuppressWarnings({
    "unused", "PMD" })
final class ConverterFixtures {

    private ConverterFixtures() {
    }

    /** The declared parameter type: final fields only, so nothing a POM can set. */
    static final class Patterns {

        private final List<String> compiled = List.of();
    }

    /** The custom converter, whose nested class is what the POM configures. */
    static final class PatternsConverter {

        private PatternsConverter() {
        }

        /** What the converter reads the POM into. */
        static class Configuration {

            private List<Definition> overrides;

            private Set<String> disabledPatterns;

            private int minLength = 8;

            /** No initializer: the static initializer of this enum fails. */
            private ScoringStrategy strategy;
        }
    }

    /** A pattern as the converter reads it. */
    static class Definition {

        private String name;

        private String regex;

        private boolean multiLine;
    }

    /** A type without a no-arg constructor: walked, without defaults. */
    static class NoDefaults {

        private int threshold = 3;

        NoDefaults(final int threshold) {
            this.threshold = threshold;
        }
    }
}
