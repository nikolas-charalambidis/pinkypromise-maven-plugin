/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.policy;

import dev.nichar.pinkypromise.compare.Level;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Derives the baseline range and the allowed level of a pull request on GitHub Actions from the branch it targets.
 *
 * <ul>
 * <li>A release branch, {@code release/X.Y.x} by default: the latest release of the line, {@code [X.Y,X.(Y+1))}, and
 * {@code patch}.</li>
 * <li>Any other branch: the latest release, {@code [0,)}, and {@code minor}; {@code major} when the pull request's
 * milestone is {@code X.0.0}.</li>
 * <li>Any other event than {@code pull_request} or {@code pull_request_target}: nothing.</li>
 * </ul>
 */
public final class GitHubPolicy {

    /** The default pattern of the release branches: {@code X} is the major and {@code Y} the minor version. */
    public static final String DEFAULT_RELEASE_BRANCH = "release/X.Y.x";

    /** Environment variable of the event that triggered the workflow. */
    private static final String GITHUB_EVENT_NAME = "GITHUB_EVENT_NAME";

    /** Environment variable of the branch a pull request targets, set on pull request events only. */
    private static final String GITHUB_BASE_REF = "GITHUB_BASE_REF";

    /** Environment variable of the JSON file with the event payload. */
    private static final String GITHUB_EVENT_PATH = "GITHUB_EVENT_PATH";

    /** The events of a pull request, which have a base branch. */
    private static final Set<String> PULL_REQUEST_EVENTS = Set.of("pull_request", "pull_request_target");

    /** The title of a milestone of a major release. */
    private static final Pattern MAJOR_MILESTONE = Pattern.compile("\\d+\\.0\\.0");

    /** The baseline range outside a release line: the latest release. */
    private static final String ANY_RELEASE = "[0,)";

    /** The prefix of the log lines. */
    private static final String PREFIX = "GitHub policy: ";

    /** The release branches, with the groups {@code major} and {@code minor}. */
    private final Pattern releaseBranch;

    /**
     * Creates the policy.
     *
     * @param releaseBranch the pattern of the release branches, e.g. {@code release/X.Y.x}: {@code X} and {@code Y}
     * stand for the major and minor version, once each; every other character is literal
     * @throws IllegalArgumentException when the pattern does not have {@code X} and {@code Y} once each
     */
    public GitHubPolicy(String releaseBranch) {
        this.releaseBranch = compile(releaseBranch);
    }

    private static Pattern compile(String template) {
        if (count(template, 'X') != 1 || count(template, 'Y') != 1) {
            throw new IllegalArgumentException("pinkypromise.releaseBranch '" + template + "' needs X (the major) and "
                + "Y (the minor version) once each, e.g. " + DEFAULT_RELEASE_BRANCH);
        }
        StringBuilder regex = new StringBuilder();
        for (char c : template.toCharArray()) {
            switch (c) {
                case 'X' -> regex.append("(?<major>\\d+)");
                case 'Y' -> regex.append("(?<minor>\\d+)");
                default -> regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(regex.toString());
    }

    private static long count(String text, char c) {
        return text.chars().filter(ch -> ch == c).count();
    }

    /**
     * Derives the baseline range and the allowed level from the GitHub Actions environment.
     *
     * @param environment reads an environment variable
     * @param warn receives a warning, e.g. when the event file cannot be read
     * @return what was derived, possibly nothing
     */
    public Derivation derive(UnaryOperator<String> environment, Consumer<String> warn) {
        String event = environment.apply(GITHUB_EVENT_NAME);
        if (isBlank(event)) {
            return Derivation.none(GITHUB_EVENT_NAME + " is not set (not on GitHub Actions), nothing derived.");
        }
        if (!PULL_REQUEST_EVENTS.contains(event)) {
            return Derivation.none("event " + event + " is not a pull request, nothing derived.");
        }
        String base = environment.apply(GITHUB_BASE_REF);
        if (isBlank(base)) {
            return Derivation.none(GITHUB_BASE_REF + " is not set, nothing derived.");
        }
        Matcher line = releaseBranch.matcher(base);
        if (line.matches()) {
            String major = new BigInteger(line.group("major")).toString();
            BigInteger minor = new BigInteger(line.group("minor"));
            String range = "[" + major + "." + minor + "," + major + "." + minor.add(BigInteger.ONE) + ")";
            return new Derivation(range, Level.PATCH, "pull request into the release branch " + base);
        }
        String milestone = milestone(environment, warn);
        if (milestone != null && MAJOR_MILESTONE.matcher(milestone.strip()).matches()) {
            return new Derivation(ANY_RELEASE, Level.MAJOR, "pull request into " + base + " with the milestone "
                + milestone.strip());
        }
        return new Derivation(ANY_RELEASE, Level.MINOR, "pull request into " + base);
    }

    /**
     * Reads {@code pull_request.milestone.title} from the event file.
     *
     * @return the title, or {@code null} when the pull request has no milestone or the file cannot be read
     */
    private static String milestone(UnaryOperator<String> environment, Consumer<String> warn) {
        String path = environment.apply(GITHUB_EVENT_PATH);
        if (isBlank(path)) {
            warn.accept(PREFIX + GITHUB_EVENT_PATH + " is not set, so the milestone is not read.");
            return null;
        }
        try {
            Object event = EventJson.parse(Files.readString(Path.of(path), StandardCharsets.UTF_8));
            return EventJson.string(event, "pull_request", "milestone", "title");
        } catch (IOException | IllegalArgumentException e) {
            warn.accept(PREFIX + "cannot read the milestone from " + path + ": " + e.getMessage());
            return null;
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /**
     * What the policy derived.
     *
     * @param baselineVersion the baseline range, or {@code null} when nothing was derived
     * @param allowedLevel the allowed level, or {@code null} when nothing was derived
     * @param reason why, e.g. {@code pull request into master}
     */
    public record Derivation(String baselineVersion, Level allowedLevel, String reason) {

        private static Derivation none(String reason) {
            return new Derivation(null, null, reason);
        }

        /**
         * Tells whether the policy derived the baseline range and the allowed level.
         *
         * @return {@code false} when it derived nothing
         */
        public boolean derived() {
            return baselineVersion != null;
        }

        /**
         * Returns the log line of the derivation.
         *
         * @return e.g. {@code GitHub policy: pull request into master: baseline [0,), allowed level minor.}
         */
        public String summary() {
            return PREFIX + (derived()
                ? reason + ": baseline " + baselineVersion + ", allowed level " + allowedLevel.label() + "."
                : reason);
        }
    }
}
