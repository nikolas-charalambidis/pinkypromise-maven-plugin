/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * A CI system whose environment tells the base branch of a build: the target branch of a pull (or merge) request, or
 * the pushed branch. A tag build has no base branch. A pull request also has a source branch, a push none.
 */
public enum Ci {

    /**
     * GitHub Actions: {@code GITHUB_BASE_REF} (source: {@code GITHUB_HEAD_REF}) on pull request events,
     * {@code GITHUB_REF_NAME} on push.
     */
    GITHUB("github", "GitHub Actions", "GITHUB_ACTIONS") {
        @Override
        Inputs read(UnaryOperator<String> environment, Consumer<String> warn) {
            String event = environment.apply("GITHUB_EVENT_NAME");
            if (isBlank(event)) {
                return Inputs.none("GITHUB_EVENT_NAME is not set (not on GitHub Actions)");
            }
            if (GITHUB_PULL_REQUEST_EVENTS.contains(event)) {
                return Inputs.of(environment.apply("GITHUB_BASE_REF"), "GITHUB_BASE_REF",
                    () -> githubMilestone(environment, warn), "the event file")
                    .withSourceBranch(environment.apply("GITHUB_HEAD_REF"), "GITHUB_HEAD_REF");
            }
            if (!"push".equals(event)) {
                return Inputs.none("GitHub event " + event + " has no base branch");
            }
            if ("tag".equals(environment.apply("GITHUB_REF_TYPE"))) {
                return Inputs.none("GitHub push of the tag " + environment.apply("GITHUB_REF_NAME"));
            }
            return Inputs.of(environment.apply("GITHUB_REF_NAME"), "GITHUB_REF_NAME");
        }
    },

    /**
     * GitLab CI: {@code CI_MERGE_REQUEST_TARGET_BRANCH_NAME} (source: {@code CI_MERGE_REQUEST_SOURCE_BRANCH_NAME}) in
     * a merge request pipeline, else {@code CI_COMMIT_BRANCH}.
     */
    GITLAB("gitlab", "GitLab CI", "GITLAB_CI") {
        @Override
        Inputs read(UnaryOperator<String> environment, Consumer<String> warn) {
            String target = environment.apply("CI_MERGE_REQUEST_TARGET_BRANCH_NAME");
            if (!isBlank(target)) {
                return Inputs.of(target, "CI_MERGE_REQUEST_TARGET_BRANCH_NAME",
                    () -> environment.apply("CI_MERGE_REQUEST_MILESTONE"), "CI_MERGE_REQUEST_MILESTONE")
                    .withSourceBranch(environment.apply("CI_MERGE_REQUEST_SOURCE_BRANCH_NAME"),
                        "CI_MERGE_REQUEST_SOURCE_BRANCH_NAME");
            }
            return branch(environment, "CI_COMMIT_BRANCH");
        }
    },

    /**
     * Bitbucket Pipelines: {@code BITBUCKET_PR_DESTINATION_BRANCH} (source: {@code BITBUCKET_BRANCH}) in a pull request
     * pipeline, else {@code BITBUCKET_BRANCH}.
     */
    BITBUCKET("bitbucket", "Bitbucket Pipelines", "BITBUCKET_BUILD_NUMBER") {
        @Override
        Inputs read(UnaryOperator<String> environment, Consumer<String> warn) {
            return pullRequestOrBranch(environment, "BITBUCKET_PR_DESTINATION_BRANCH", "BITBUCKET_BRANCH",
                "BITBUCKET_BRANCH");
        }
    },

    /**
     * Azure Pipelines: {@code SYSTEM_PULLREQUEST_TARGETBRANCH} (source: {@code SYSTEM_PULLREQUEST_SOURCEBRANCH}) in a
     * pull request build, else {@code BUILD_SOURCEBRANCH}, without {@code refs/heads/}; another ref, such as a tag, has
     * no base branch.
     */
    AZURE("azure", "Azure Pipelines", "TF_BUILD") {
        @Override
        Inputs read(UnaryOperator<String> environment, Consumer<String> warn) {
            String target = environment.apply("SYSTEM_PULLREQUEST_TARGETBRANCH");
            String name = isBlank(target) ? "BUILD_SOURCEBRANCH" : "SYSTEM_PULLREQUEST_TARGETBRANCH";
            String ref = isBlank(target) ? environment.apply(name) : target;
            if (isBlank(ref)) {
                return Inputs.none(name + " is not set");
            }
            if (ref.startsWith("refs/") && !ref.startsWith(HEADS)) {
                return Inputs.none(name + " " + ref + " is not a branch");
            }
            // A pull request from GitHub has the bare branch name.
            Inputs inputs = Inputs.of(withoutHeads(ref), name);
            return isBlank(target) ? inputs
                : inputs.withSourceBranch(withoutHeads(environment.apply("SYSTEM_PULLREQUEST_SOURCEBRANCH")),
                    "SYSTEM_PULLREQUEST_SOURCEBRANCH");
        }
    },

    /**
     * Jenkins (multibranch pipelines): {@code CHANGE_TARGET} (source: {@code CHANGE_BRANCH}) in a pull request build,
     * else {@code BRANCH_NAME}; a tag build ({@code TAG_NAME} set) has no base branch.
     */
    JENKINS("jenkins", "Jenkins", "JENKINS_URL") {
        @Override
        Inputs read(UnaryOperator<String> environment, Consumer<String> warn) {
            String tag = environment.apply("TAG_NAME");
            if (isBlank(environment.apply("CHANGE_TARGET")) && !isBlank(tag)) {
                return Inputs.none("Jenkins build of the tag " + tag);
            }
            return pullRequestOrBranch(environment, "CHANGE_TARGET", "CHANGE_BRANCH", "BRANCH_NAME");
        }
    };

    /** The value of {@code ci} that detects the CI from its marker variable. */
    public static final String AUTO = "auto";

    /** The GitHub Actions events of a pull request, which have a base branch. */
    private static final Set<String> GITHUB_PULL_REQUEST_EVENTS = Set.of("pull_request", "pull_request_target");

    /** The prefix of a branch ref. */
    private static final String HEADS = "refs/heads/";

    /** The value of {@code ci}, e.g. {@code github}. */
    private final String id;

    /** The name in log lines, e.g. {@code GitHub Actions}. */
    private final String title;

    /** The environment variable that the CI always sets. */
    private final String marker;

    Ci(String id, String title, String marker) {
        this.id = id;
        this.title = title;
        this.marker = marker;
    }

    /**
     * Reads the base branch and the milestone from the CI's environment.
     *
     * @param environment reads an environment variable
     * @param warn receives a warning, e.g. when the milestone cannot be read
     * @return the inputs, possibly without a base branch
     */
    abstract Inputs read(UnaryOperator<String> environment, Consumer<String> warn);

    /**
     * Returns the value of {@code ci}.
     *
     * @return e.g. {@code github}
     */
    public String id() {
        return id;
    }

    /**
     * Returns the CI of a value of {@code ci}.
     *
     * @param value e.g. {@code github} or {@code auto}, case-insensitive
     * @param environment reads an environment variable, for {@code auto}
     * @return the CI, or empty when {@code auto} detects none
     * @throws IllegalArgumentException when the value is unknown
     */
    public static Optional<Ci> of(String value, UnaryOperator<String> environment) {
        String id = value.strip().toLowerCase(Locale.ROOT);
        if (AUTO.equals(id)) {
            return Arrays.stream(values()).filter(ci -> !isBlank(environment.apply(ci.marker))).findFirst();
        }
        return Optional.of(Arrays.stream(values()).filter(ci -> ci.id.equals(id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown pinkypromise.ci '" + value + "'; use "
                + AUTO + ", " + Arrays.stream(values()).map(Ci::id).collect(Collectors.joining(", ")))));
    }

    /**
     * Returns the marker variables that {@code auto} looks for.
     *
     * @return e.g. {@code GITHUB_ACTIONS, GITLAB_CI, ...}
     */
    static String markers() {
        return Arrays.stream(values()).map(ci -> ci.marker).collect(Collectors.joining(", "));
    }

    @Override
    public String toString() {
        return title;
    }

    private static Inputs pullRequestOrBranch(UnaryOperator<String> environment,
                                              String target,
                                              String source,
                                              String branch) {
        String value = environment.apply(target);
        return isBlank(value) ? branch(environment, branch)
            : Inputs.of(value, target).withSourceBranch(environment.apply(source), source);
    }

    /** Strips {@code refs/heads/} from a ref. */
    private static String withoutHeads(String ref) {
        return ref != null && ref.startsWith(HEADS) ? ref.substring(HEADS.length()) : ref;
    }

    private static Inputs branch(UnaryOperator<String> environment, String name) {
        String value = environment.apply(name);
        return isBlank(value) ? Inputs.none(name + " is not set (a tag build?)") : Inputs.of(value, name);
    }

    /**
     * Reads {@code pull_request.milestone.title} from the GitHub Actions event file.
     *
     * @return the title, or {@code null} when the pull request has no milestone or the file cannot be read
     */
    private static String githubMilestone(UnaryOperator<String> environment, Consumer<String> warn) {
        String path = environment.apply("GITHUB_EVENT_PATH");
        if (isBlank(path)) {
            warn.accept(Inputs.PREFIX + "GITHUB_EVENT_PATH is not set, so the milestone is not read.");
            return null;
        }
        try {
            Object event = EventJson.parse(Files.readString(Path.of(path), StandardCharsets.UTF_8));
            return EventJson.string(event, "pull_request", "milestone", "title");
        } catch (IOException | IllegalArgumentException e) {
            warn.accept(Inputs.PREFIX + "cannot read the milestone from " + path + ": " + e.getMessage());
            return null;
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
