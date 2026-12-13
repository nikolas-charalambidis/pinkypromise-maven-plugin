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

## Notes

- The baseline JAR and the versions of a range are resolved from the project and plugin repositories. A release whose deployment is not yet published (e.g. still "validated" in the Central Portal) is not in the metadata yet, so a range picks the release before it.
- An exact version works too, e.g. from the latest `vX.Y.*` tag (`git tag --list 'v1.1.*' --sort=-v:refname | head -n 1`, with `fetch-depth: 0`).
- Offline, or with a baseline that is not in a repository, use `-Dpinkypromise.baseline=<jar, plugin.xml or contract file>` together with `allowedLevel`.
- Keep `verify-dump` in the regular build, so the contract file is current before `check` runs in the pull request.
