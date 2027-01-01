/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Version arithmetic: comparing minimum Java and Maven versions, and the SemVer level a version bump allows.
 */
public final class Versions {

    /** A run of digits. */
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private Versions() {
    }

    /**
     * Compares two versions numerically, segment by segment. Qualifiers ({@code -SNAPSHOT}, {@code -rc1}) are ignored.
     *
     * @param a the first version
     * @param b the second version
     * @return negative, zero or positive as a is lower than, equal to, or higher than b
     */
    public static int compare(String a, String b) {
        List<Integer> x = numbers(a);
        List<Integer> y = numbers(b);
        for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
            int left = i < x.size() ? x.get(i) : 0;
            int right = i < y.size() ? y.get(i) : 0;
            if (left != right) {
                return Integer.compare(left, right);
            }
        }
        return 0;
    }

    /**
     * Returns the highest level a release may need when going from the baseline to the target version, under SemVer:
     * the level of the step.
     *
     * @param baseline the released baseline version, e.g. {@code 1.1.0}
     * @param target the version being built, e.g. {@code 1.1.1}
     * @return the allowed level
     * @throws IllegalArgumentException when the target is not higher than the baseline
     */
    public static Level allowedLevel(String baseline, String target) {
        List<Integer> base = triple(baseline);
        List<Integer> next = triple(target);
        if (compare(target, baseline) <= 0) {
            throw new IllegalArgumentException(
                "The target version " + target + " is not higher than the baseline " + baseline);
        }
        if (!next.get(0).equals(base.get(0))) {
            return Level.MAJOR;
        }
        return next.get(1).equals(base.get(1)) ? Level.PATCH : Level.MINOR;
    }

    /**
     * Tells whether a version is in initial development (SemVer major version zero, {@code 0.y.z}), where anything
     * may change at any time.
     *
     * @param version the version, e.g. {@code 0.3.1}
     * @return {@code true} when its major number is 0
     */
    public static boolean initialDevelopment(String version) {
        return triple(version).get(0) == 0;
    }

    private static List<Integer> triple(String version) {
        List<Integer> numbers = numbers(version);
        while (numbers.size() < 3) {
            numbers.add(0);
        }
        return numbers;
    }

    private static List<Integer> numbers(String version) {
        List<Integer> numbers = new ArrayList<>();
        // Only the numeric release part, so 1.2.3-SNAPSHOT and 1.2.3-rc1 compare as 1.2.3.
        String release = version.strip().split("[-+]", 2)[0];
        Matcher matcher = NUMBER.matcher(release);
        while (matcher.find()) {
            numbers.add(Integer.parseInt(matcher.group()));
        }
        return numbers;
    }

    /**
     * Compares two Java versions like {@link #compare(String, String)}, where a legacy {@code 1.8} counts as 8.
     *
     * @param a the first Java version
     * @param b the second Java version
     * @return negative, zero or positive as a is lower than, equal to, or higher than b
     */
    public static int compareJava(String a, String b) {
        return compare(modernJava(a), modernJava(b));
    }

    private static String modernJava(String version) {
        String stripped = version.strip();
        return stripped.startsWith("1.") ? stripped.substring(2) : stripped;
    }
}
