# CI setup

`check` needs two things a CI-friendly build often does not know: the **baseline** (the last release of the line) and the **allowed level** (or the target version). With `<version>${revision}</version>` the project version is a placeholder such as `0.0.0-SNAPSHOT`, so derive both in the workflow and pass them as properties.

## GitHub Actions

`-Dpinkypromise.policy=github` derives both on a pull request (`pull_request` or `pull_request_target` event) from the branch it targets (`GITHUB_BASE_REF`):

| Base branch | Baseline | Allowed level |
|---|---|---|
| `release/X.Y.x` | `[X.Y,X.(Y+1))`, the latest release of the line | `patch` |
| any other, e.g. `master` | `[0,)`, the latest release | `minor`, or `major` when the pull request's milestone is `X.0.0` |

The milestone is read from the event file (`$GITHUB_EVENT_PATH`, `pull_request.milestone.title`). Before the first release of a line the range has no release, and the check is skipped. On any other event nothing is derived, and `check` runs as without the policy.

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
      - run: mvn -B -ntp -U verify -Dpinkypromise.policy=github
```

`check` logs what it derived:

```
[INFO] GitHub policy: pull request into the release branch release/1.1.x: baseline [1.1,1.2), allowed level patch.
[INFO] Baseline: 1.1.3, the highest release in [1.1,1.2).
```

- Release branches named differently: `-Dpinkypromise.releaseBranch=maintenance-X.Y`, where `X` stands for the major and `Y` for the minor version.
- `baselineVersion`, `baseline`, `allowedLevel` and `targetVersion` set explicitly win over what the policy derives, e.g. `-Dpinkypromise.allowedLevel=major` for a breaking pull request without a milestone.
- Another policy (other branch names, other CI) passes `-Dpinkypromise.baselineVersion` and `-Dpinkypromise.allowedLevel` itself; see [Baseline range](configuration.md#baseline-range).

The Markdown report lands in the job summary (`githubSummary`), violations are annotated at the changed lines of the contract file (`githubAnnotations`), and the JSON is in `target/pinkypromise-report.json`. Pin the actions by commit SHA in your own workflow.

To introduce the check without blocking pull requests, add `-Dpinkypromise.failOnViolation=false` until it has proven itself; violations are then warnings.

## Release

A pull request check that only warns does not stop a release whose version step is too small, for example a patch release that adds a parameter. Run `check` in the release build too, with the release version as the project version (`-Drevision=X.Y.Z`), `-Dpinkypromise.baselineVersion='[0,)'` and no `allowedLevel`:

- The baseline is the highest release lower than the target, on any line: `1.0.5` for `1.0.6` (a newer `1.1.1` is left out), `1.1.1` for `1.2.0`. A release of the target version itself is left out too, so a re-run of a release still compares with the one before it.
- The allowed level is the version step from that baseline: `patch` for `1.0.5` to `1.0.6`, `minor` for `1.1.1` to `1.2.0`, `major` for `1.1.1` to `2.0.0`. Below `1.0.0` a minor step allows a major change and a patch step a minor one.
- Keep `failOnViolation=true` (the default), so the release fails before anything is deployed.

Do not set `allowedLevel` here: with it, the range is not limited to versions lower than the target, so a release on an older line would be compared with the newest release of all. When the project version is a placeholder, `-Dpinkypromise.targetVersion=X.Y.Z` works instead of `-Drevision`. Before the first release the range has no release, and the check is skipped.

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
