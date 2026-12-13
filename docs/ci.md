# CI setup

`check` needs two things a CI-friendly build often does not know: the **baseline** (the last release of the line) and the **allowed level** (or the target version). With `<version>${revision}</version>` the project version is a placeholder such as `0.0.0-SNAPSHOT`, so derive both in the workflow and pass them as properties.

## GitHub Actions

The baseline is the latest release of the line: the range `[X.Y,X.(Y+1))` on `release/X.Y.x`, and `[0,)` otherwise. The allowed level is `patch` on `release/X.Y.x`, `minor` on the default branch, and `major` when the pull request's milestone is `X.0.0`. Before the first release of a line the range has no release, and the check is skipped.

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
      - name: Baseline Range and Allowed Level
        id: policy
        env:
          BASE_REF: ${{ github.base_ref }}
          MILESTONE: ${{ github.event.pull_request.milestone.title }}
        run: |
          if [[ "$BASE_REF" =~ ^release/([0-9]+)\.([0-9]+)\.x$ ]]; then
            major=${BASH_REMATCH[1]}; minor=${BASH_REMATCH[2]}
            range="[$major.$minor,$major.$((minor + 1)))"
            allowed='patch'
          else
            range='[0,)'
            allowed='minor'
            if [[ "$MILESTONE" =~ ^[0-9]+\.0\.0$ ]]; then allowed='major'; fi
          fi
          { echo "range=$range"; echo "allowed=$allowed"; } >> "$GITHUB_OUTPUT"
      - name: Check the Plugin Contract
        env:
          RANGE: ${{ steps.policy.outputs.range }}
          ALLOWED: ${{ steps.policy.outputs.allowed }}
        # -U: a release published since the cached metadata was written is seen.
        run: mvn -B -ntp -U verify -Dpinkypromise.baselineVersion="$RANGE" -Dpinkypromise.allowedLevel="$ALLOWED"
```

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

## Notes

- The baseline JAR and the versions of a range are resolved from the project and plugin repositories. A release whose deployment is not yet published (e.g. still "validated" in the Central Portal) is not in the metadata yet, so a range picks the release before it.
- An exact version works too, e.g. from the latest `vX.Y.*` tag (`git tag --list 'v1.1.*' --sort=-v:refname | head -n 1`, with `fetch-depth: 0`).
- Offline, or with a baseline that is not in a repository, use `-Dpinkypromise.baseline=<jar, plugin.xml or contract file>` together with `allowedLevel`.
- Keep `verify-dump` in the regular build, so the contract file is current before `check` runs in the pull request.
