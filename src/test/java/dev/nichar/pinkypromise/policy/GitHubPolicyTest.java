/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.policy.GitHubPolicy.Derivation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GitHubPolicyTest {

    @TempDir
    Path dir;

    private final Map<String, String> environment = new HashMap<>();

    private final List<String> warnings = new ArrayList<>();

    private Derivation derive() {
        return derive(GitHubPolicy.DEFAULT_RELEASE_BRANCH);
    }

    private Derivation derive(String releaseBranch) {
        return new GitHubPolicy(releaseBranch).derive(environment::get, warnings::add);
    }

    private void pullRequest(String base) {
        environment.put("GITHUB_EVENT_NAME", "pull_request");
        environment.put("GITHUB_BASE_REF", base);
    }

    private void event(String json) throws IOException {
        Path file = dir.resolve("event.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        environment.put("GITHUB_EVENT_PATH", file.toString());
    }

    /** An event of a pull request with a milestone; the pull request's own title must not be taken for it. */
    private static String milestone(String title) {
        return """
               {"action": "opened", "number": 42, "pull_request": {"title": "3.0.0", "draft": false,
                 "labels": [{"name": "breaking"}], "milestone": {"number": 1, "title": "%s",
                 "creator": {"login": "octocat"}, "description": null}}}
               """.replace("%s", title);
    }

    @Test
    void defaultBranchAllowsMinor() throws IOException {
        pullRequest("master");
        event("{\"pull_request\": {\"title\": \"2.0.0\", \"milestone\": null}}");

        Derivation derivation = derive();

        assertThat(derivation.derived()).isTrue();
        assertThat(derivation.baselineVersion()).isEqualTo("[0,)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(derivation.summary())
            .isEqualTo("GitHub policy: pull request into master: baseline [0,), allowed level minor.");
        assertThat(warnings).isEmpty();
    }

    @Test
    void releaseBranchAllowsPatchOfItsLine() {
        pullRequest("release/1.1.x");

        Derivation derivation = derive();

        assertThat(derivation.baselineVersion()).isEqualTo("[1.1,1.2)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.PATCH);
        assertThat(derivation.summary()).isEqualTo(
            "GitHub policy: pull request into the release branch release/1.1.x: baseline [1.1,1.2), allowed level patch.");
    }

    @Test
    void releaseBranchNeverReadsTheMilestone() throws IOException {
        pullRequest("release/2.19.x");
        event(milestone("3.0.0"));

        Derivation derivation = derive();

        assertThat(derivation.baselineVersion()).isEqualTo("[2.19,2.20)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.PATCH);
    }

    @Test
    void featureBranchAllowsMinor() throws IOException {
        pullRequest("feature/github-policy");
        event(milestone("1.3.0"));

        Derivation derivation = derive();

        assertThat(derivation.baselineVersion()).isEqualTo("[0,)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.MINOR);
    }

    @Test
    void majorMilestoneAllowsMajor() throws IOException {
        pullRequest("master");
        event(milestone(" 2.0.0 "));

        Derivation derivation = derive();

        assertThat(derivation.baselineVersion()).isEqualTo("[0,)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.MAJOR);
        assertThat(derivation.summary()).isEqualTo(
            "GitHub policy: pull request into master with the milestone 2.0.0: baseline [0,), allowed level major.");
    }

    @Test
    void pullRequestTargetIsAPullRequest() {
        pullRequest("release/1.0.x");
        environment.put("GITHUB_EVENT_NAME", "pull_request_target");

        assertThat(derive().baselineVersion()).isEqualTo("[1.0,1.1)");
    }

    @Test
    void otherEventDerivesNothing() {
        environment.put("GITHUB_EVENT_NAME", "push");
        environment.put("GITHUB_BASE_REF", "");

        Derivation derivation = derive();

        assertThat(derivation.derived()).isFalse();
        assertThat(derivation.baselineVersion()).isNull();
        assertThat(derivation.allowedLevel()).isNull();
        assertThat(derivation.summary()).isEqualTo("GitHub policy: event push is not a pull request, nothing derived.");
    }

    @Test
    void outsideGitHubActionsDerivesNothing() {
        assertThat(derive().summary())
            .isEqualTo("GitHub policy: GITHUB_EVENT_NAME is not set (not on GitHub Actions), nothing derived.");
    }

    @Test
    void pullRequestWithoutBaseRefDerivesNothing() {
        environment.put("GITHUB_EVENT_NAME", "pull_request");

        Derivation derivation = derive();

        assertThat(derivation.derived()).isFalse();
        assertThat(derivation.summary()).isEqualTo("GitHub policy: GITHUB_BASE_REF is not set, nothing derived.");
    }

    @Test
    void customReleaseBranch() {
        pullRequest("maintenance-3.4");

        assertThat(derive("maintenance-X.Y").baselineVersion()).isEqualTo("[3.4,3.5)");
        // The default pattern does not match it, and the custom one not the default branches.
        assertThat(derive().baselineVersion()).isEqualTo("[0,)");
        pullRequest("release/3.4.x");
        assertThat(derive("maintenance-X.Y").baselineVersion()).isEqualTo("[0,)");
    }

    @Test
    void releaseBranchCharactersAreLiteral() {
        pullRequest("release/1a1.x");

        assertThat(derive().allowedLevel()).isEqualTo(Level.MINOR);
    }

    @Test
    void releaseBranchNeedsMajorAndMinorOnce() {
        for (String pattern : List.of("release/X.x", "release/Y.x", "release/X.X.Y")) {
            assertThatThrownBy(() -> new GitHubPolicy(pattern)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("pinkypromise.releaseBranch '" + pattern + "' needs X (the major) and Y (the minor "
                    + "version) once each, e.g. release/X.Y.x");
        }
    }

    @Test
    void missingEventPathWarnsAndAllowsMinor() {
        pullRequest("master");

        assertThat(derive().allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(warnings)
            .containsExactly("GitHub policy: GITHUB_EVENT_PATH is not set, so the milestone is not read.");
    }

    @Test
    void unreadableEventFileWarnsAndAllowsMinor() {
        pullRequest("master");
        environment.put("GITHUB_EVENT_PATH", dir.resolve("missing.json").toString());

        assertThat(derive().allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(warnings).singleElement().asString()
            .startsWith("GitHub policy: cannot read the milestone from " + dir.resolve("missing.json"));
    }

    @Test
    void invalidEventFileWarnsAndAllowsMinor() throws IOException {
        pullRequest("master");
        event("{\"pull_request\": ");

        assertThat(derive().allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(warnings).singleElement().asString().endsWith("Invalid JSON at offset 17: unexpected end");
    }
}
