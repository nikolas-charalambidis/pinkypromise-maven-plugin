# CI setup

`check` needs two things a CI-friendly build often does not know: the **baseline** (the last release of the line) and the **allowed level** (or the target version). With `<version>${revision}</version>` the project version is a placeholder such as `0.0.0-SNAPSHOT`, so `check` derives both from the branch the change goes into, with [branch rules](configuration.md#branch-rules):

| Base branch | Baseline | Allowed level |
|---|---|---|
| `release/X.Y.x` | `[X.Y,X.(Y+1))`, the latest release of the line | `patch` |
| any other, e.g. `master` | `[0,)`, the latest release | `minor`, or `major` when the milestone is `X.0.0` |

These are the defaults; `<branchRules>` replaces them, and a rule's `<milestones>` set which milestone raises the allowed level to which, never lowering it (see [Custom branch rules](#custom-branch-rules)). The base branch is a pull request's target branch, or the pushed branch on a push. `-Dpinkypromise.ci` reads it, the source branch of a pull request (for rules with a `sourceBranch`) and the milestone from the CI's environment:

| `ci` | Pull (merge) request | Source branch | Push | Milestone |
|---|---|---|---|---|
| `github` | `GITHUB_BASE_REF` (`pull_request`, `pull_request_target`) | `GITHUB_HEAD_REF` | `GITHUB_REF_NAME` (`push`) | `pull_request.milestone.title` in `$GITHUB_EVENT_PATH` |
| `gitlab` | `CI_MERGE_REQUEST_TARGET_BRANCH_NAME` | `CI_MERGE_REQUEST_SOURCE_BRANCH_NAME` | `CI_COMMIT_BRANCH` | `CI_MERGE_REQUEST_MILESTONE` |
| `bitbucket` | `BITBUCKET_PR_DESTINATION_BRANCH` | `BITBUCKET_BRANCH` | `BITBUCKET_BRANCH` | |
| `azure` | `SYSTEM_PULLREQUEST_TARGETBRANCH` | `SYSTEM_PULLREQUEST_SOURCEBRANCH` | `BUILD_SOURCEBRANCH` | |
| `jenkins` | `CHANGE_TARGET` | `CHANGE_BRANCH` | `BRANCH_NAME` | |
| `auto` | the CI whose marker is set: `GITHUB_ACTIONS`, `GITLAB_CI`, `BITBUCKET_BUILD_NUMBER`, `TF_BUILD` or `JENKINS_URL` | | | |

- `refs/heads/` is removed from Azure's refs.
- The source branch is read only in a pull (merge) request build; a push has none, so a rule with a `sourceBranch` does not match it. On Bitbucket `BITBUCKET_BRANCH` is the source branch only when `BITBUCKET_PR_DESTINATION_BRANCH` is set.
- A tag build has no base branch, and nothing is derived: a GitHub `push` of a tag (`GITHUB_REF_TYPE=tag`), a GitLab or Bitbucket tag pipeline (no `CI_COMMIT_BRANCH` or `BITBUCKET_BRANCH`), an Azure `refs/tags/` ref, a Jenkins build with `TAG_NAME`. So does a GitHub event other than a pull request or `push` (e.g. `schedule`), and `auto` outside a known CI.
- `-Dpinkypromise.baseBranch`, `-Dpinkypromise.sourceBranch` and `-Dpinkypromise.milestone` set explicitly win over the CI's values, and work without `ci` on any CI.
- `baselineVersion`, `baseline`, `allowedLevel` and `targetVersion` set explicitly win over what the rules derive, e.g. `-Dpinkypromise.allowedLevel=major` for a breaking change without a milestone.
- A project version that is a release, e.g. `1.3.0` with `-Drevision=1.3.0`, keeps the baseline below it, so a re-run of the `1.3.0` release compares with the release before it, not with `1.3.0` itself. A SNAPSHOT such as `0.0.0-SNAPSHOT` limits nothing: the baseline is the highest release in the range. See [Baseline range](configuration.md#baseline-range).
- Before the first release of a line the range has no release, and the check is skipped. When nothing is derived, `check` runs as without the rules.

## GitHub Actions

```yaml
on:
  pull_request:
    branches: [ master, 'release/**' ]

permissions:
  contents: read

jobs:
  semver:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
        with:
          persist-credentials: false
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '17'
          cache: maven
      # -U: a release published since the cached metadata was written is seen.
      - run: mvn -B -ntp -U verify -Dpinkypromise.ci=github
```

`check` logs where the base branch came from, the rule that matched and what it derived:

```
[INFO] Branch rules: base branch release/1.1.x (GITHUB_BASE_REF) matches the rule release/{X}.{Y}.x: baseline [1.1,1.2), allowed level patch.
[INFO] Baseline: 1.1.3, the highest release in [1.1,1.2).
```

The Markdown report lands in the job summary (`githubSummary`), violations are annotated at the changed lines of the contract file (`githubAnnotations`), and the JSON is in `target/pinkypromise-report.json`. Pin the actions by commit SHA in your own workflow.

To introduce the check without blocking pull requests, add `-Dpinkypromise.failOnViolation=false` until it has proven itself; violations are then warnings.

## GitLab CI

In a merge request pipeline the target branch and the milestone of the merge request are used; in a branch pipeline the branch itself.

```yaml
semver:
  image: maven:3-eclipse-temurin-17
  rules:
    - if: $CI_PIPELINE_SOURCE == "merge_request_event"
    - if: $CI_COMMIT_BRANCH
  script:
    - mvn -B -ntp -U verify -Dpinkypromise.ci=gitlab
```

## Other CI

On Bitbucket Pipelines, Azure Pipelines or Jenkins (multibranch), `-Dpinkypromise.ci=bitbucket`, `azure` or `jenkins` works the same way, and `-Dpinkypromise.ci=auto` detects the CI. On any other CI pass the base branch (and the milestone, if any) yourself:

```shell
mvn -B -ntp -U verify -Dpinkypromise.baseBranch="$TARGET_BRANCH" -Dpinkypromise.milestone="$MILESTONE"
```

## Custom branch rules

Other branch names, such as `develop` and `support/X.x`, need their own rules in the plugin configuration. They replace the defaults, and the first that matches wins:

```xml
<plugin>
    <groupId>dev.nichar</groupId>
    <artifactId>pinkypromise-maven-plugin</artifactId>
    <configuration>
        <branchRules>
            <branchRule>
                <branch>dependabot/*</branch>
                <skip>true</skip>                  <!-- pushes to Dependabot's branches: no check -->
            </branchRule>
            <branchRule>
                <branch>*</branch>
                <sourceBranch>dependabot/*</sourceBranch>
                <skip>true</skip>                  <!-- Dependabot's pull requests: no check -->
            </branchRule>
            <branchRule>
                <branch>support/{X}.x</branch>
                <baseline>[{X},{X+1})</baseline>   <!-- the latest release of the major version -->
                <allowedLevel>patch</allowedLevel>
                <milestones>                       <!-- the highest level of those matching the whole milestone applies -->
                    <milestone>
                        <pattern>\d+\.\d+\.0</pattern>  <!-- a minor release of the line, e.g. 1.4.0 -->
                        <allowedLevel>minor</allowedLevel>
                    </milestone>
                </milestones>
            </branchRule>
            <branchRule>
                <branch>develop</branch>
                <baseline>[0,)</baseline>
                <allowedLevel>minor</allowedLevel>
                <majorMilestone>\d+\.0\.0</majorMilestone>
            </branchRule>
        </branchRules>
    </configuration>
</plugin>
```

Pull requests from a `dependabot/*` branch into any branch are skipped by the second rule: a rule with a `sourceBranch` matches only pull requests whose source branch matches too. On `support/1.x` a change with the milestone `1.4.0` may be minor, any other stays patch; on `develop` the milestone `2.0.0` allows major (`majorMilestone` is a shorthand for a `milestones` entry with `major`). Every matching entry applies, so the highest level wins whatever their order; a milestone never lowers a rule's level, and it is read only when an entry could raise it. A base branch that no rule matches, here `main` or a feature branch, derives nothing; add a `*` rule last to cover them. See [Branch rules](configuration.md#branch-rules) for the syntax.

## Release

A pull request check that only warns does not stop a release whose version step is too small, for example a patch release that adds a parameter. Run `check` in the release build too, with the release version as the project version (`-Drevision=X.Y.Z`), `-Dpinkypromise.baselineVersion='[0,)'` and no `allowedLevel`:

- The baseline is the highest release lower than the target, on any line: `1.0.5` for `1.0.6` (a newer `1.1.1` is left out), `1.1.1` for `1.2.0`. A release of the target version itself is left out too, so a re-run of a release still compares with the one before it.
- The allowed level is the version step from that baseline: `patch` for `1.0.5` to `1.0.6`, `minor` for `1.1.1` to `1.2.0`, `major` for `1.1.1` to `2.0.0`. Below `1.0.0` a minor step allows a major change and a patch step a minor one.
- Keep `failOnViolation=true` (the default), so the release fails before anything is deployed.

Do not set `allowedLevel` here: the allowed level should follow the version step, and a fixed one would let a patch release add a parameter or fail a major release. When the project version is a placeholder, `-Dpinkypromise.targetVersion=X.Y.Z` works instead of `-Drevision`. Before the first release the range has no release, and the check is skipped.

```yaml
      - name: Build and Verify
        env:
          VERSION: ${{ steps.release_version.outputs.version }}
        # -U: the release before this one is seen even when the cached metadata is older.
        run: >-
          mvn -B -ntp -U clean verify
          -Drevision="$VERSION"
          -Dpinkypromise.baselineVersion='[0,)'
```

Run it in the build that verifies the release, before the step that deploys it, as `check` is bound to `verify`. A separate deploy build without `baselineVersion` skips the check; do not pass `-Dpinkypromise.skip` there, as it also skips `embed` and the deployed JAR would lack its contract.

## Labeling pull requests

A pull request from a fork gets a read-only token in `pull_request` workflows, so it cannot be labeled there. A `pull_request_target` workflow has a token that can label it, but runs with the base repository's secrets and permissions, so it must never build or run the pull request's code: not its sources, not its `pom.xml`, not its `.mvn/` (extensions and `maven.config` run on any Maven call in that directory). `compare` needs no project, so the workflow checks out nothing: it fetches the contract file of the base and of the pull request's head through the API, as data, and compares them with a released pinkypromise.

```yaml
name: Contract Label

on:
  pull_request_target: # zizmor: ignore[dangerous-triggers] no checkout, no PR code is run; only its contract file is read as data
    branches: [ master, 'release/**' ]
    paths: [ 'src/main/contract/plugin-contract.txt' ]
    types: [ opened, synchronize, reopened ]

permissions: {}

jobs:
  label:
    runs-on: ubuntu-latest
    timeout-minutes: 5
    permissions:
      contents: read       # Read the contract files
      pull-requests: write # Label the pull request
      issues: write        # Create the label when it does not exist
    steps:
      # No cache: a pull_request_target job must not restore what another workflow could have written.
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '17'
      - name: Compare the contract files
        env:
          GH_TOKEN: ${{ github.token }}
          GH_REPO: ${{ github.repository }}
          BASE_SHA: ${{ github.event.pull_request.base.sha }}
          HEAD_SHA: ${{ github.event.pull_request.head.sha }}
          PINKYPROMISE: dev.nichar:pinkypromise-maven-plugin:1.0.0 # A released version, never the pull request's
        run: |
          file=src/main/contract/plugin-contract.txt
          mkdir -p base pr
          # The head commit of a fork's pull request can be read from the base repository too.
          gh api "repos/$GH_REPO/contents/$file?ref=$BASE_SHA" -H 'Accept: application/vnd.github.raw' > base/plugin-contract.txt \
            || : > base/plugin-contract.txt # A new contract file: every line is an addition
          if ! gh api "repos/$GH_REPO/contents/$file?ref=$HEAD_SHA" -H 'Accept: application/vnd.github.raw' > pr/plugin-contract.txt; then
            echo "The pull request removes $file; nothing to compare."
            exit 0
          fi
          mvn -B -ntp "$PINKYPROMISE:compare" \
            -Dpinkypromise.old=base/plugin-contract.txt -Dpinkypromise.new=pr/plugin-contract.txt
      - name: Label Breaking Changes
        env:
          GH_TOKEN: ${{ github.token }}
          GH_REPO: ${{ github.repository }}
          PR: ${{ github.event.pull_request.number }}
        run: |
          [ -f target/pinkypromise-report.json ] || exit 0
          level=$(jq -r .level target/pinkypromise-report.json)
          echo "Needed level: $level"
          if [ "$level" = major ]; then
            if ! gh api "repos/$GH_REPO/labels/breaking" --silent 2>/dev/null; then
              gh label create breaking --color B60205 --description "Breaking change: needs a major release"
            fi
            gh api --method POST "repos/$GH_REPO/issues/$PR/labels" -f 'labels[]=breaking' --silent
          fi
```

- Unlike a grep of the diff for removed lines, the level follows the [Rules](rules.md): a deprecation is minor and `boolean` to `Boolean` a patch, so neither is labeled `breaking`.
- `<ignore>`s in the POM are not applied (see [Comparing two files](configuration.md#comparing-two-files)), so an accepted breaking change is still labeled. The label is not removed automatically, as it may have been set by hand (e.g. for a `feat!:` title); remove it when it does not apply.
- The report lands in the job summary, and `-Dpinkypromise.allowedLevel=minor` would also fail the job on a breaking change; the label is the only output here, so the workflow only reports.
- Pin the actions by commit SHA, and pinkypromise by an exact released version.

## Notes

- The baseline JAR and the versions of a range are resolved from the project and plugin repositories. A release whose deployment is not yet published (e.g. still "validated" in the Central Portal) is not in the metadata yet, so a range picks the release before it.
- An exact version works too, e.g. from the latest `vX.Y.*` tag (`git tag --list 'v1.1.*' --sort=-v:refname | head -n 1`, with `fetch-depth: 0`).
- Offline, or with a baseline that is not in a repository, use `-Dpinkypromise.baseline=<jar, plugin.xml or contract file>` together with `allowedLevel`.
- Keep `verify-dump` in the regular build, so the contract file is current before `check` runs in the pull request.
