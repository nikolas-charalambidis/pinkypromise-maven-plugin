/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

/**
 * An enum parameter type like facepalm's {@code ScoringStrategy}: constants with bodies, unsorted, and a static
 * initializer that fails, so reading its constants must not initialize it.
 */
public enum ScoringStrategy {

    WEIGHTED_QUADRATIC {

        @Override
        double calculate(int risk, int confidence) {
            return risk * risk / 100.0 * 0.8 + confidence * 0.2;
        }
    },

    AVERAGE {

        @Override
        double calculate(int risk, int confidence) {
            return (risk + confidence) / 2.0;
        }
    },

    GATEKEEPER {

        @Override
        double calculate(int risk, int confidence) {
            return risk >= 90 ? Math.max(risk, confidence) : (risk + confidence) / 2.0;
        }
    };

    /** A public field that is not a constant. */
    public static final String DEFAULT = "WEIGHTED_QUADRATIC";

    static {
        fail();
    }

    abstract double calculate(int risk, int confidence);

    private static void fail() {
        throw new IllegalStateException("ScoringStrategy must not be initialized");
    }
}
