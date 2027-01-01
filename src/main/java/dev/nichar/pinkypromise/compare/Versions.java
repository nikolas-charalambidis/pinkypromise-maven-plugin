/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.maven.artifact.versioning.ComparableVersion;

/**
 * Version arithmetic: ordering versions as Maven does, comparing minimum Java versions, the SemVer level a version bump
 * allows, and telling pre-releases from releases.
 */
public final class Versions {

    /** A run of digits. */
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /** The numeric part at the start of a version, e.g. {@code 1.2.3} of {@code 1.2.3.CR1}. */
    private static final Pattern NUMERIC_PREFIX = Pattern.compile("\\d+(?:\\.\\d+)*");

    private Versions() {
    }

    /**
     * Compares two versions with Maven's own ordering ({@link ComparableVersion}), the ordering the baseline selection
     * uses: {@code 1.0} equals {@code 1.0.0} and {@code 1.0.Final}, {@code 1.0.1.CR1} and {@code 1.0.1-SNAPSHOT} are
     * lower than {@code 1.0.1}, and {@code 1.0.1.sp1} is higher.
     *
     * @param a the first version
     * @param b the second version
     * @return negative, zero or positive as a is lower than, equal to, or higher than b
     */
    public static int compare(String a, String b) {
        return new ComparableVersion(a.strip()).compareTo(new ComparableVersion(b.strip()));
    }

    /** Compares two versions numerically, segment by segment, ignoring qualifiers ({@code -SNAPSHOT}, {@code -rc1}). */
    private static int compareNumbers(String a, String b) {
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

    /**
     * Returns the version a release that needs a level should get after the baseline: the numeric {@code X.Y.Z} of the
     * baseline (qualifiers dropped, missing parts 0) raised by the level.
     *
     * @param baseline the released baseline version, e.g. {@code 1.2.3}
     * @param level the level the changes need
     * @param zeroMajorAllowsBreaking whether a major change of a baseline in initial development ({@code 0.y.z})
     * raises the minor number, as {@link #initialDevelopment(String)} lets anything change there
     * @return e.g. {@code 1.2.4} for none or patch, {@code 1.3.0} for minor, {@code 2.0.0} for major
     */
    public static String nextVersion(String baseline, Level level, boolean zeroMajorAllowsBreaking) {
        List<Integer> base = triple(baseline);
        int major = base.get(0);
        int minor = base.get(1);
        int patch = base.get(2);
        return switch (level) {
            case NONE, PATCH -> major + "." + minor + "." + (patch + 1);
            case MINOR -> major + "." + (minor + 1) + ".0";
            case MAJOR -> zeroMajorAllowsBreaking && major == 0 ? "0." + (minor + 1) + ".0" : (major + 1) + ".0.0";
        };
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
     * Tells whether a version is a pre-release. With a pattern, the pattern alone decides: the version is a
     * pre-release when the pattern matches it whole. Without one, Maven's own ordering decides: the version is a
     * pre-release when {@link ComparableVersion} sorts it below its numeric part, so {@code 1.2.3-rc-1},
     * {@code 1.2.3.CR1}, {@code 1.2.3.Beta2}, {@code 1.2.3.M1} and {@code 1.2.3-SNAPSHOT} are pre-releases, while
     * {@code 1.2.3.Final}, {@code 1.2.3-ga} and {@code 1.2.3.sp1} are releases. A version that does not start with a
     * number is not a pre-release by this rule.
     *
     * @param version the version
     * @param pattern the pattern of pre-release versions, or {@code null} for Maven's ordering
     * @return {@code true} when the version is a pre-release
     */
    public static boolean isPreRelease(String version, Pattern pattern) {
        if (pattern != null) {
            return pattern.matcher(version).matches();
        }
        Matcher matcher = NUMERIC_PREFIX.matcher(version);
        if (!matcher.lookingAt()) {
            return false;
        }
        return new ComparableVersion(version).compareTo(new ComparableVersion(matcher.group())) < 0;
    }

    /**
     * Compares two Java versions numerically, segment by segment, ignoring qualifiers, where a legacy {@code 1.8}
     * counts as 8.
     *
     * @param a the first Java version
     * @param b the second Java version
     * @return negative, zero or positive as a is lower than, equal to, or higher than b
     */
    public static int compareJava(String a, String b) {
        return compareNumbers(modernJava(a), modernJava(b));
    }

    private static String modernJava(String version) {
        String stripped = version.strip();
        return stripped.startsWith("1.") ? stripped.substring(2) : stripped;
    }
}
