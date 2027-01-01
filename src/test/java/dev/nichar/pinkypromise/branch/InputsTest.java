/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

/** The inputs of each CI, of explicit values, and the detection of the CI. */
class InputsTest {

    @TempDir
    Path dir;

    private final Map<String, String> environment = new HashMap<>();

    private final List<String> warnings = new ArrayList<>();

    private Inputs resolve(String ci) {
        return resolve(null, null, ci);
    }

    private Inputs resolve(String baseBranch, String milestone, String ci) {
        return Inputs.resolve(baseBranch, null, milestone, ci, environment::get, warnings::add);
    }

    private void env(String... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            environment.put(pairs[i], pairs[i + 1]);
        }
    }

    private static void assertBase(Inputs inputs, String baseBranch, String source) {
        assertThat(inputs.baseBranch()).isEqualTo(baseBranch);
        assertThat(inputs.baseBranchSource()).isEqualTo(source);
    }

    private static void assertNone(Inputs inputs, String reason) {
        assertBase(inputs, null, reason);
        assertThat(inputs.milestone().get()).isNull();
    }

    private void eventFile(String json) throws IOException {
        Path file = dir.resolve("event.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        environment.put("GITHUB_EVENT_PATH", file.toString());
    }

    @Test
    void githubPullRequestReadsTheMilestoneFromTheEventFile() throws IOException {
        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_BASE_REF", "master", "GITHUB_REF_NAME", "42/merge");
        // The pull request's own title must not be taken for the milestone.
        eventFile("""
                  {"action": "opened", "number": 42, "pull_request": {"title": "3.0.0", "draft": false,
                    "labels": [{"name": "breaking"}], "milestone": {"number": 1, "title": "2.0.0",
                    "creator": {"login": "octocat"}, "description": null}}}
                  """);

        Inputs inputs = resolve("github");

        assertBase(inputs, "master", "GITHUB_BASE_REF");
        assertThat(inputs.milestone().get()).isEqualTo("2.0.0");
        assertThat(inputs.milestoneSource()).isEqualTo("the event file");
        assertThat(warnings).isEmpty();
    }

    @Test
    void githubPullRequestTargetIsAPullRequest() throws IOException {
        env("GITHUB_EVENT_NAME", "pull_request_target", "GITHUB_BASE_REF", "release/1.0.x");
        eventFile("{\"pull_request\": {\"milestone\": null}}");

        Inputs inputs = resolve("github");

        assertBase(inputs, "release/1.0.x", "GITHUB_BASE_REF");
        assertThat(inputs.milestone().get()).isNull();
    }

    @Test
    void githubPullRequestWithoutBaseRef() {
        env("GITHUB_EVENT_NAME", "pull_request");

        assertNone(resolve("github"), "GITHUB_BASE_REF is not set");
    }

    @Test
    void githubMissingEventPathWarns() {
        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_BASE_REF", "master");

        assertThat(resolve("github").milestone().get()).isNull();
        assertThat(warnings)
            .containsExactly("Branch rules: GITHUB_EVENT_PATH is not set, so the milestone is not read.");
    }

    @Test
    void githubUnreadableEventFileWarns() {
        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_BASE_REF", "master", "GITHUB_EVENT_PATH",
            dir.resolve("missing.json").toString());

        assertThat(resolve("github").milestone().get()).isNull();
        assertThat(warnings).singleElement().asString()
            .startsWith("Branch rules: cannot read the milestone from " + dir.resolve("missing.json"));
    }

    @Test
    void githubInvalidEventFileWarns() throws IOException {
        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_BASE_REF", "master");
        eventFile("{\"pull_request\": ");

        assertThat(resolve("github").milestone().get()).isNull();
        assertThat(warnings).singleElement().asString().endsWith("Invalid JSON at offset 17: unexpected end");
    }

    @Test
    void githubPushOfABranch() {
        env("GITHUB_EVENT_NAME", "push", "GITHUB_REF_TYPE", "branch", "GITHUB_REF_NAME", "release/1.0.x",
            "GITHUB_BASE_REF", "");

        Inputs inputs = resolve("github");

        assertBase(inputs, "release/1.0.x", "GITHUB_REF_NAME");
        assertThat(inputs.milestone().get()).isNull();
    }

    @Test
    void githubPushOfATag() {
        env("GITHUB_EVENT_NAME", "push", "GITHUB_REF_TYPE", "tag", "GITHUB_REF_NAME", "v1.0.0");

        assertNone(resolve("github"), "GitHub push of the tag v1.0.0");
    }

    @Test
    void githubOtherEvent() {
        env("GITHUB_EVENT_NAME", "schedule", "GITHUB_REF_NAME", "master");

        assertNone(resolve("github"), "GitHub event schedule has no base branch");
    }

    @Test
    void githubOutsideGitHubActions() {
        assertNone(resolve("github"), "GITHUB_EVENT_NAME is not set (not on GitHub Actions)");
    }

    @Test
    void gitlabMergeRequest() {
        env("CI_MERGE_REQUEST_TARGET_BRANCH_NAME", "main", "CI_MERGE_REQUEST_MILESTONE", "2.0.0", "CI_COMMIT_BRANCH",
            "feature");

        Inputs inputs = resolve("gitlab");

        assertBase(inputs, "main", "CI_MERGE_REQUEST_TARGET_BRANCH_NAME");
        assertThat(inputs.milestone().get()).isEqualTo("2.0.0");
        assertThat(inputs.milestoneSource()).isEqualTo("CI_MERGE_REQUEST_MILESTONE");
    }

    @Test
    void gitlabBranchAndTagPipelines() {
        env("CI_COMMIT_BRANCH", "release/2.1.x");
        assertBase(resolve("gitlab"), "release/2.1.x", "CI_COMMIT_BRANCH");

        environment.clear();
        env("CI_COMMIT_TAG", "v2.1.0");
        assertNone(resolve("gitlab"), "CI_COMMIT_BRANCH is not set (a tag build?)");
    }

    @Test
    void bitbucket() {
        env("BITBUCKET_PR_DESTINATION_BRANCH", "main", "BITBUCKET_BRANCH", "feature");
        assertBase(resolve("bitbucket"), "main", "BITBUCKET_PR_DESTINATION_BRANCH");

        environment.clear();
        env("BITBUCKET_BRANCH", "develop");
        assertBase(resolve("bitbucket"), "develop", "BITBUCKET_BRANCH");

        environment.clear();
        env("BITBUCKET_TAG", "v1.0.0");
        assertNone(resolve("bitbucket"), "BITBUCKET_BRANCH is not set (a tag build?)");
    }

    @Test
    void azure() {
        env("SYSTEM_PULLREQUEST_TARGETBRANCH", "refs/heads/release/1.0.x", "BUILD_SOURCEBRANCH", "refs/pull/1/merge");
        assertBase(resolve("azure"), "release/1.0.x", "SYSTEM_PULLREQUEST_TARGETBRANCH");

        // A pull request from a GitHub repository has the bare branch name.
        env("SYSTEM_PULLREQUEST_TARGETBRANCH", "main");
        assertBase(resolve("azure"), "main", "SYSTEM_PULLREQUEST_TARGETBRANCH");

        environment.clear();
        env("BUILD_SOURCEBRANCH", "refs/heads/develop");
        assertBase(resolve("azure"), "develop", "BUILD_SOURCEBRANCH");

        env("BUILD_SOURCEBRANCH", "refs/tags/v1.0.0");
        assertNone(resolve("azure"), "BUILD_SOURCEBRANCH refs/tags/v1.0.0 is not a branch");

        environment.clear();
        assertNone(resolve("azure"), "BUILD_SOURCEBRANCH is not set");
    }

    @Test
    void jenkins() {
        env("CHANGE_TARGET", "main", "BRANCH_NAME", "PR-7");
        assertBase(resolve("jenkins"), "main", "CHANGE_TARGET");

        environment.clear();
        env("BRANCH_NAME", "release/1.0.x");
        assertBase(resolve("jenkins"), "release/1.0.x", "BRANCH_NAME");

        // A tag build has the tag as its BRANCH_NAME.
        env("BRANCH_NAME", "v1.0.0", "TAG_NAME", "v1.0.0");
        assertNone(resolve("jenkins"), "Jenkins build of the tag v1.0.0");

        environment.clear();
        assertNone(resolve("jenkins"), "BRANCH_NAME is not set (a tag build?)");
    }

    @Test
    void autoDetectsTheCiFromItsMarker() {
        env("GITLAB_CI", "true", "CI_COMMIT_BRANCH", "main");
        assertBase(resolve(" Auto "), "main", "CI_COMMIT_BRANCH, GitLab CI detected");

        environment.clear();
        env("BITBUCKET_BUILD_NUMBER", "12", "BITBUCKET_BRANCH", "main");
        assertBase(resolve("auto"), "main", "BITBUCKET_BRANCH, Bitbucket Pipelines detected");

        environment.clear();
        env("TF_BUILD", "True", "BUILD_SOURCEBRANCH", "refs/heads/main");
        assertBase(resolve("auto"), "main", "BUILD_SOURCEBRANCH, Azure Pipelines detected");

        environment.clear();
        env("JENKINS_URL", "https://ci.example.com/", "BRANCH_NAME", "main");
        assertBase(resolve("auto"), "main", "BRANCH_NAME, Jenkins detected");

        environment.clear();
        env("GITHUB_ACTIONS", "true", "GITHUB_EVENT_NAME", "push", "GITHUB_REF_NAME", "main");
        assertBase(resolve("auto"), "main", "GITHUB_REF_NAME, GitHub Actions detected");
    }

    @Test
    void autoKeepsTheReasonWhenTheDetectedCiHasNoBaseBranch() {
        env("GITHUB_ACTIONS", "true", "GITHUB_EVENT_NAME", "push", "GITHUB_REF_TYPE", "tag", "GITHUB_REF_NAME",
            "v1.0.0");

        assertNone(resolve("auto"), "GitHub push of the tag v1.0.0");
    }

    @Test
    void autoWithoutACi() {
        assertNone(resolve("auto"), "ci=auto detects no CI (none of GITHUB_ACTIONS, GITLAB_CI, BITBUCKET_BUILD_NUMBER, "
            + "TF_BUILD, JENKINS_URL is set)");
    }

    @Test
    void ciIsCaseInsensitive() {
        env("BRANCH_NAME", "main");

        assertBase(resolve("JENKINS"), "main", "BRANCH_NAME");
    }

    @Test
    void unknownCiIsAnError() {
        assertThatThrownBy(() -> resolve("travis")).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Unknown pinkypromise.ci 'travis'; use auto, github, gitlab, bitbucket, azure, jenkins");
    }

    @Test
    void explicitValuesWinOverTheCi() {
        env("CI_MERGE_REQUEST_TARGET_BRANCH_NAME", "main", "CI_MERGE_REQUEST_MILESTONE", "2.0.0");

        Inputs inputs = resolve(" develop ", "3.0.0", "gitlab");

        assertBase(inputs, "develop", "pinkypromise.baseBranch");
        assertThat(inputs.milestone().get()).isEqualTo("3.0.0");
        assertThat(inputs.milestoneSource()).isEqualTo("pinkypromise.milestone");
    }

    @Test
    void explicitBaseBranchWithTheCiMilestone() {
        env("CI_MERGE_REQUEST_TARGET_BRANCH_NAME", "main", "CI_MERGE_REQUEST_MILESTONE", "2.0.0");

        Inputs inputs = resolve("develop", " ", "gitlab");

        assertBase(inputs, "develop", "pinkypromise.baseBranch");
        assertThat(inputs.milestone().get()).isEqualTo("2.0.0");
        assertThat(inputs.milestoneSource()).isEqualTo("CI_MERGE_REQUEST_MILESTONE");
    }

    @Test
    void explicitBaseBranchWithoutCi() {
        Inputs inputs = resolve("main", null, null);

        assertBase(inputs, "main", "pinkypromise.baseBranch");
        assertThat(inputs.milestone().get()).isNull();
    }

    @Test
    void nothingSet() {
        assertNone(resolve(null, null, " "), "neither pinkypromise.baseBranch nor pinkypromise.ci is set");
    }

    private static void assertSource(Inputs inputs, String sourceBranch, String source) {
        assertThat(inputs.sourceBranch()).isEqualTo(sourceBranch);
        assertThat(inputs.sourceBranchSource()).isEqualTo(source);
    }

    @Test
    void githubSourceBranchOnPullRequestsOnly() {
        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_BASE_REF", "master", "GITHUB_HEAD_REF",
            "dependabot/maven/foo");
        assertSource(resolve("github"), "dependabot/maven/foo", "GITHUB_HEAD_REF");

        env("GITHUB_EVENT_NAME", "pull_request_target");
        assertSource(resolve("github"), "dependabot/maven/foo", "GITHUB_HEAD_REF");

        env("GITHUB_EVENT_NAME", "push", "GITHUB_REF_TYPE", "branch", "GITHUB_REF_NAME", "master");
        assertSource(resolve("github"), null, null);

        env("GITHUB_EVENT_NAME", "pull_request", "GITHUB_HEAD_REF", " ");
        assertSource(resolve("github"), null, null);
    }

    @Test
    void gitlabSourceBranchInMergeRequestPipelines() {
        env("CI_MERGE_REQUEST_TARGET_BRANCH_NAME", "main", "CI_MERGE_REQUEST_SOURCE_BRANCH_NAME", "feature/x",
            "CI_COMMIT_BRANCH", "feature/x");
        assertSource(resolve("gitlab"), "feature/x", "CI_MERGE_REQUEST_SOURCE_BRANCH_NAME");

        environment.clear();
        env("CI_COMMIT_BRANCH", "feature/x");
        assertSource(resolve("gitlab"), null, null);
    }

    @Test
    void bitbucketSourceBranchInPullRequestPipelines() {
        env("BITBUCKET_PR_DESTINATION_BRANCH", "main", "BITBUCKET_BRANCH", "feature/x");
        assertSource(resolve("bitbucket"), "feature/x", "BITBUCKET_BRANCH");

        environment.clear();
        env("BITBUCKET_BRANCH", "feature/x");
        assertSource(resolve("bitbucket"), null, null);
    }

    @Test
    void azureSourceBranchInPullRequestBuilds() {
        env("SYSTEM_PULLREQUEST_TARGETBRANCH", "refs/heads/main", "SYSTEM_PULLREQUEST_SOURCEBRANCH",
            "refs/heads/feature/x");
        assertSource(resolve("azure"), "feature/x", "SYSTEM_PULLREQUEST_SOURCEBRANCH");

        // A pull request from a GitHub repository has the bare branch name.
        env("SYSTEM_PULLREQUEST_TARGETBRANCH", "main", "SYSTEM_PULLREQUEST_SOURCEBRANCH", "feature/y");
        assertSource(resolve("azure"), "feature/y", "SYSTEM_PULLREQUEST_SOURCEBRANCH");

        environment.clear();
        env("BUILD_SOURCEBRANCH", "refs/heads/feature/x", "SYSTEM_PULLREQUEST_SOURCEBRANCH", "refs/heads/feature/x");
        assertSource(resolve("azure"), null, null);
    }

    @Test
    void jenkinsSourceBranchInPullRequestBuilds() {
        env("CHANGE_TARGET", "main", "CHANGE_BRANCH", "feature/x", "BRANCH_NAME", "PR-7");
        assertSource(resolve("jenkins"), "feature/x", "CHANGE_BRANCH");

        environment.clear();
        env("BRANCH_NAME", "feature/x");
        assertSource(resolve("jenkins"), null, null);
    }

    @Test
    void autoKeepsTheSourceBranch() {
        env("JENKINS_URL", "https://ci.example.com/", "CHANGE_TARGET", "main", "CHANGE_BRANCH", "feature/x");

        Inputs inputs = resolve("auto");

        assertBase(inputs, "main", "CHANGE_TARGET, Jenkins detected");
        assertSource(inputs, "feature/x", "CHANGE_BRANCH");
    }

    @Test
    void explicitSourceBranchWinsOverTheCi() {
        env("CHANGE_TARGET", "main", "CHANGE_BRANCH", "feature/x");

        Inputs inputs = Inputs.resolve(null, " dependabot/x ", null, "jenkins", environment::get, warnings::add);

        assertBase(inputs, "main", "CHANGE_TARGET");
        assertSource(inputs, "dependabot/x", "pinkypromise.sourceBranch");
    }

    @Test
    void explicitSourceBranchWithoutCi() {
        Inputs inputs = Inputs.resolve("master", "dependabot/x", null, null, environment::get, warnings::add);

        assertBase(inputs, "master", "pinkypromise.baseBranch");
        assertSource(inputs, "dependabot/x", "pinkypromise.sourceBranch");
        assertSource(resolve("master", null, null), null, null);
    }

    @Test
    void ciNamesItself() {
        assertThat(Ci.GITHUB).hasToString("GitHub Actions");
        assertThat(Ci.AZURE.id()).isEqualTo("azure");
    }
}
