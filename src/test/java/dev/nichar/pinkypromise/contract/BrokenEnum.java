/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

/**
 * An enum with a public field of a nested type; {@code ClassReaderTest} loads it without that type.
 */
public enum BrokenEnum {
    ONE;

    /** A field whose type is missing when only this class is on the class path. */
    public static Helper helper;

    /** The type of {@link #helper}. */
    public static final class Helper {
    }
}
