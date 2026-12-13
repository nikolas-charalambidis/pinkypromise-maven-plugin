/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Beans with initial values for {@link DefaultReaderTest}, modeled on facepalm-maven-plugin's {@code ScoringConfig}
 * and {@code EvaluatorConfig}.
 */
@SuppressWarnings({
    "unused", "PMD" })
final class DefaultFixtures {

    private DefaultFixtures() {
    }

    /** An enum with constant bodies, as facepalm's {@code ScoringStrategy}. */
    enum Strategy {

        AVERAGE {

            @Override
            int weight() {
                return 1;
            }
        },

        WEIGHTED_QUADRATIC {

            @Override
            int weight() {
                return 2;
            }
        };

        abstract int weight();
    }

    /** Scalars, as facepalm's {@code ScoringConfig}. */
    static class Scoring {

        private Strategy strategy = Strategy.WEIGHTED_QUADRATIC;

        private int errorThreshold = 80;

        private Integer warningThreshold = 40;

        private double weight = 0.5;

        private long maxFileSizeBytes = 5L * 1024 * 1024;

        private char separator = ';';

        private boolean failOnError = true;

        private BigDecimal ratio = new BigDecimal("1.25");

        private String label = "scoring";

        private String empty = "";

        private String none;

        private File reportDir = new File("target/facepalm");

        private Path cacheDir = Path.of("target", "cache");
    }

    /** Collections and arrays, as facepalm's {@code EvaluatorConfig}. */
    static class Evaluator {

        private List<String> testPathMarkers = List.of("test", "mock", "spec");

        private Set<String> highRiskExtensions = Set.of(".yml", ".env", ".properties");

        private List<String> emptyMarkers = new ArrayList<>();

        private List<String> noMarkers;

        private String[] keywords = {
            "dummy", "fake" };

        private int[] weights = {
            3, 1, 2 };

        private List<Strategy> strategies = List.of(Strategy.WEIGHTED_QUADRATIC, Strategy.AVERAGE);

        private List<String> withNull = Arrays.asList("a", null);

        private List<Object> withBean = List.of(new Object());

        private Map<String, String> byName = Map.of("a", "b");

        private Object other = new Object();

        private String multiLine = "first\nsecond";
    }

    /** Properties without a field: their getters have the defaults. */
    static class SetterOnly {

        public void setLevel(final String level) {
            // Parsed elsewhere.
        }

        private String getLevel() {
            return "high";
        }

        public void setEnabled(final boolean enabled) {
            // Stored elsewhere.
        }

        boolean isEnabled() {
            return true;
        }

        public void setUnreadable(final String unreadable) {
            // No getter.
        }

        public void setBroken(final String broken) {
            // The getter fails.
        }

        public String getBroken() {
            throw new IllegalStateException("not yet");
        }
    }

    /** A private constructor, which Maven calls too. */
    static final class Private {

        private String mode;

        private Private() {
            mode = "strict";
        }
    }

    /** Records the thread context class loader its constructor runs with. */
    static class ContextLoader {

        private String loader = Thread.currentThread().getContextClassLoader().getName();
    }

    /** No no-arg constructor: skipped. */
    static class NoDefaultConstructor {

        private String name;

        NoDefaultConstructor(final String name) {
            this.name = name;
        }
    }

    /** A constructor that throws: skipped. */
    static class ThrowingConstructor {

        private String name = "never";

        ThrowingConstructor() {
            throw new IllegalStateException("no configuration");
        }
    }

    /** A static initializer that fails: skipped. */
    static class FailingInitializer {

        /** Never set. */
        static final String VALUE;

        static {
            if (Boolean.parseBoolean("true")) {
                throw new IllegalStateException("no environment");
            }
            VALUE = "never";
        }

        private String name = "never";
    }

    /** Abstract: skipped. */
    abstract static class Abstract {

        private String name = "never";
    }

    /** A bean holding an abstract bean and one without a no-arg constructor. */
    static class Holder {

        private Abstract first;

        private NoDefaultConstructor second;

        private int count = 2;
    }

    /** Three levels of beans, each with a default. */
    static class Outer {

        private Middle middle = new Middle();

        private String name = "outer";
    }

    /** The second level. */
    static class Middle {

        private Inner inner;

        private int level = 2;
    }

    /** The third level. */
    static class Inner {

        private String leaf = "deep";
    }
}
