# Configuration

## Goals

| Goal | Default phase | What it does |
|---|---|---|
| `pinkypromise:check` | `verify` | Compares the built `plugin.xml`, with the constants of enum parameters, with the baseline release (its embedded contract, otherwise its `plugin.xml`) and fails when the needed SemVer level exceeds the allowed one. Without a baseline it does nothing. Resolves the runtime dependencies. |
| `pinkypromise:dump` | `process-classes` | Writes the contract as a committed, human-readable file, one line per goal and parameter. See [Contract file](contract-file.md). |
| `pinkypromise:verify-dump` | `verify` | Fails when the committed contract file is stale, so every contract change is a reviewed diff. |
| `pinkypromise:embed` | `process-classes` | Writes the contract, with the constants of enum parameters, to `META-INF/pinkypromise/plugin-contract.txt` in the build output, so it is packaged into the JAR and later releases are compared with it. Resolves the runtime dependencies; reads the classes without running their code. See [Embedded contract](contract-file.md#embedded-contract). |
| `pinkypromise:compare` | none | Compares two contracts given as files (each a contract file, a `plugin.xml` or a plugin JAR) and reports the needed SemVer level, without a project or a build. Fails only with `allowedLevel`. See [Comparing two files](#comparing-two-files). |

Goals only run on `maven-plugin` projects; others are skipped. `compare` needs no project at all.

```xml
<plugin>
    <groupId>dev.nichar</groupId>
    <artifactId>pinkypromise-maven-plugin</artifactId>
    <version>${pinkypromise.version}</version>
    <executions>
        <execution>
            <goals>
                <goal>embed</goal>
                <goal>check</goal>
                <goal>verify-dump</goal>
            </goals>
        </execution>
    </executions>
</plugin>
```

```shell
mvn verify -Dpinkypromise.baselineVersion=1.1.0 -Dpinkypromise.targetVersion=1.1.1
mvn verify -Dpinkypromise.baselineVersion=1.1.0 -Dpinkypromise.allowedLevel=patch   # e.g. on release/1.1.x
mvn process-classes pinkypromise:dump                                                 # update the committed contract
```

## Parameters

| Parameter | Property | Goal | Default | Description |
|---|---|---|---|---|
| `baselineVersion` | `pinkypromise.baselineVersion` | check | | Released version to compare with, resolved as `groupId:artifactId:jar:version` from the project and plugin repositories. A version range such as `[1.1,1.2)` or `[0,)` selects the highest release in it; see [Baseline range](#baseline-range). |
| `preReleasePattern` | `pinkypromise.preReleasePattern` | check | Maven's version ordering | A regular expression that matches the whole of a pre-release version, which a `baselineVersion` range leaves out, e.g. `.*-(SNAPSHOT\|internal)`. When set, it alone decides; see [Baseline range](#baseline-range). |
| `baseline` | `pinkypromise.baseline` | check | | Local baseline instead: a plugin JAR (its embedded contract when it has one, otherwise its `plugin.xml`), a `plugin.xml` or a contract file. Needs `allowedLevel`. Useful offline. |
| `targetVersion` | `pinkypromise.targetVersion` | check | project version | Version being released. The allowed level is the step from the baseline (below 1.0.0 with `zeroMajorAllowsBreaking`, a minor step allows major, a patch step minor); see [Allowed level](rules.md#allowed-level). Set it when the project version is a CI-friendly placeholder such as `0.0.0-SNAPSHOT`. |
| `allowedLevel` | `pinkypromise.allowedLevel` | check, compare | | `patch`, `minor` or `major`, instead of `targetVersion`. `compare` without it only reports. |
| `zeroMajorAllowsBreaking` | `pinkypromise.zeroMajorAllowsBreaking` | check | `true` | With a baseline in initial development (`0.y.z`), raise the derived allowed level: a minor step of `targetVersion` (`0.1.0` → `0.2.0`) allows major, a patch step minor, and a branch rule's `minor` allows major. A branch rule's `patch` and an explicit `allowedLevel` are kept. `false`: 0.y.z follows the same rules as 1.0.0 and above. See [Allowed level](rules.md#allowed-level). |
| `baseBranch` | `pinkypromise.baseBranch` | check | | The branch the change goes into: a pull request's target branch, or the pushed branch. The first matching [branch rule](#branch-rules) derives `baselineVersion` and `allowedLevel`. Not set: read from the CI with `ci`. |
| `sourceBranch` | `pinkypromise.sourceBranch` | check | | The source branch of a pull request, e.g. `dependabot/maven/foo`. A [branch rule](#branch-rules) with a `sourceBranch` matches only when it is known and matches. Not set: read from the CI with `ci`; a push has none. |
| `milestone` | `pinkypromise.milestone` | check | | The milestone of the change, e.g. `2.0.0`; the highest level of a rule's `milestones` and `majorMilestone` that match it raises the allowed level. Not set: read from the CI with `ci`, where the CI has one. |
| `ci` | `pinkypromise.ci` | check | | Read `baseBranch`, `sourceBranch` and `milestone` from a CI's environment when they are not set: `github`, `gitlab`, `bitbucket`, `azure`, `jenkins`, or `auto` to detect the CI; see [CI setup](ci.md). |
| `branchRules` | | check | `release/{X}.{Y}.x` and `*` | The rules that map the base branch to the baseline and the allowed level, or skip the check; see [Branch rules](#branch-rules). |
| `ignores` | | check | | Accepted changes; see [Ignores](#ignores). |
| `behaviorChanges` | | check | | Behavior changes the descriptor cannot show; see [Behavior changes](#behavior-changes). |
| `failOnViolation` | `pinkypromise.failOnViolation` | check, compare | `true` | Fail, or only warn. |
| `outputDirectory` | `pinkypromise.outputDirectory` | check, compare | `${project.build.directory}`; `compare`: `target` in the directory Maven runs in | Where `pinkypromise-report.md` and `pinkypromise-report.json` go. |
| `githubSummary` | `pinkypromise.githubSummary` | check, compare | `true` | Append the Markdown report to `$GITHUB_STEP_SUMMARY` when set. |
| `githubAnnotations` | `pinkypromise.githubAnnotations` | check | on GitHub Actions | Print GitHub annotations for a violation; see [Reports](#reports). Not set: only when `GITHUB_ACTIONS=true`. |
| `sectionsDirectory` | `pinkypromise.sectionsDirectory` | check | `${project.build.outputDirectory}/META-INF/pinkypromise/extra` | The [extra sections](contract-file.md#extra-sections) the build writes, one `<section>.txt` per section. A baseline JAR carries them at `META-INF/pinkypromise/extra/`, where the default puts them. |
| `contractFile` | `pinkypromise.contractFile` | check, dump, verify-dump | `src/main/contract/plugin-contract.txt` | The committed contract. `check` uses it to place annotations at the changed lines. |
| `oldContract` | `pinkypromise.old` | compare | | The old contract, e.g. of the base branch: a contract file, a `plugin.xml`, or a plugin JAR (its embedded contract when it has one, otherwise its `plugin.xml`). Required. |
| `newContract` | `pinkypromise.new` | compare | | The new contract, e.g. of a pull request, in the same forms. Required. |
| `skip` | `pinkypromise.skip` | all | `false` | Skip. |

`embed` takes only `skip`; it always writes to `${project.build.outputDirectory}/META-INF/pinkypromise/plugin-contract.txt`, where `check` looks for it. In the same build, `check` reuses that file as the current contract when it is at least as new as `plugin.xml` (`descriptor`), instead of reading the classes again, so a type that cannot be loaded is warned about once; otherwise `check` reads the classes itself.

`allowedLevel` and `targetVersion` are mutually exclusive. With a local `baseline` the baseline version is unknown, so `allowedLevel` is required.

The allowed level is `allowedLevel` when set; otherwise the step from the baseline to `targetVersion`, or the level of the matching [branch rule](#branch-rules). A baseline in initial development (`0.y.z`) raises a derived level with `zeroMajorAllowsBreaking` (the default), as SemVer lets anything change before 1.0.0; `check` logs it:

```
[INFO] Baseline 0.3.1 is in initial development (0.y.z): major changes are allowed (pinkypromise.zeroMajorAllowsBreaking).
```

## Comparing two files

`compare` runs without a project (`requiresProject = false`), so it needs neither a `pom.xml` nor a build. Run it by its coordinates:

```shell
mvn dev.nichar:pinkypromise-maven-plugin:${pinkypromise.version}:compare \
    -Dpinkypromise.old=base/plugin-contract.txt -Dpinkypromise.new=pr/plugin-contract.txt
```

```
[INFO] Old contract: plugin-contract.txt.
[INFO] New contract: plugin-contract.txt.
[INFO] Plugin contract compared with plugin-contract.txt: 2 change(s).
[INFO] [minor] param greet.name: deprecated=true added (deprecated; plan its removal for the next major release)
[INFO] [minor] goal wave: added (new goal)
[INFO] Needs: minor.
```

- Each file is read by its name, as the local `baseline` of `check`: a `.jar` from its embedded contract when it has one, otherwise from its `META-INF/maven/plugin.xml`; a `.xml` as a plugin descriptor; any other file as a contract file.
- The reports are those of `check` (see [Reports](#reports)), written to `target/` in the directory Maven runs in. Without `allowedLevel`, the JSON has `"allowed": null` and `"violated": false`, and `level` is the level the change needs; it has no `nextVersion`, as the files have no versions.
- Without `allowedLevel` the goal never fails. With it, it fails when the change needs more, or only warns with `failOnViolation=false`.
- `<ignore>` and `<behaviorChange>` are not supported: they are configured in the plugin's POM, which `compare` does not read (a workflow that must not build a pull request should not evaluate its POM either). Every change counts, so an ignored change raises the reported level; check it in the `check` report of the build.
- Keys that only one of the contracts can have are not compared, as in `check`; see [Embedded contract](contract-file.md#embedded-contract).

See [CI setup](ci.md#labeling-pull-requests) for a workflow that labels pull requests with it.

## Baseline range

`baselineVersion` also takes a Maven version range, so CI does not have to look the last release up:

```shell
mvn verify -Dpinkypromise.baselineVersion='[0,)' -Dpinkypromise.allowedLevel=minor        # master: the latest release
mvn verify -Dpinkypromise.baselineVersion='[1.1,1.2)' -Dpinkypromise.allowedLevel=patch   # release/1.1.x
```

- The versions come from the repository metadata (`maven-metadata.xml`); the highest release in the range is the baseline.
- Pre-releases are left out. Maven's own version ordering tells them apart: a version is a pre-release when Maven sorts it below its numeric part. So `1.2.3-SNAPSHOT`, `1.2.3-rc-1`, `1.2.3-beta`, `1.2.3.CR1`, `1.2.3.Beta2` and `1.2.3.M1` are pre-releases, while `1.2.3.Final`, `1.2.3-ga` and `1.2.3.sp1` are releases. A version that does not start with a number is a release.
- For a scheme Maven reads differently, e.g. `1.2.3-internal`, which Maven sorts above `1.2.3`, set `preReleasePattern`: a regular expression that matches the whole version, e.g. `-Dpinkypromise.preReleasePattern='.*-(SNAPSHOT|internal)'`. When set, it alone decides, so include every qualifier to leave out.
- Only releases lower than the target version count, in Maven's version ordering (`1.2.3.CR1` is lower than `1.2.3`, `1.2.3.sp1` higher), so a build of a version that is already released (e.g. a re-run of the release) does not compare with itself. The target version is `targetVersion`, or the project version. A SNAPSHOT project version, e.g. the CI-friendly `0.0.0-SNAPSHOT`, limits nothing when `allowedLevel` is set (explicitly or by the [branch rules](#branch-rules)), as every release is above it; without `allowedLevel` it still counts, as the allowed level is the step to it. `since` of a [behavior change](#behavior-changes) and `until` of an [ignore](#ignores) use the same ordering. If the range has releases but none is lower, the check fails, as the target is probably wrong or already released.
- A range without a release, e.g. before the first release of a line, skips the check.
- Maven caches remote metadata (daily by default). Run CI with `-U`, so a release published since is seen.

## Branch rules

With `baseBranch`, or `ci` to read it from the CI, `check` derives `baselineVersion` and `allowedLevel` from the branch the change goes into. The first `<branchRule>` whose `branch` matches the base branch wins. Without `<branchRules>` these two apply:

```xml
<configuration>
    <branchRules>
        <branchRule>
            <branch>release/{X}.{Y}.x</branch>
            <baseline>[{X}.{Y},{X}.{Y+1})</baseline>   <!-- the latest release of the line -->
            <allowedLevel>patch</allowedLevel>
        </branchRule>
        <branchRule>
            <branch>*</branch>
            <baseline>[0,)</baseline>                  <!-- the latest release -->
            <allowedLevel>minor</allowedLevel>
            <majorMilestone>\d+\.0\.0</majorMilestone>
        </branchRule>
    </branchRules>
</configuration>
```

- `branch`: `{X}`, `{Y}` and `{Z}` capture a version number (digits), each at most once; `*` matches any characters, `/` included; every other character is literal. Mandatory.
- `sourceBranch`: optional, the source branch of a pull request, with the same syntax as `branch` except that placeholders are not allowed (only `*`; `{X}` there is an error). A rule with it matches only when the source branch is known (from `sourceBranch` or the CI) and matches, in addition to `branch`; on a push, which has no source branch, it never matches. `check` then logs the source branch too:

  ```
  [INFO] Branch rules: base branch release/1.2.x (GITHUB_BASE_REF) with source branch hotfix/foo (GITHUB_HEAD_REF) matches the rule release/{X}.{Y}.x from hotfix/*: baseline [1.2,1.3), allowed level patch.
  ```
- `baseline`: a version or a [range](#baseline-range); `{X}`, `{Y}`, `{Z}`, `{X+1}`, `{Y+1}` and `{Z+1}` are replaced by the captured numbers (`release/1.9.x` gives `[1.9,1.10)`; `hotfix/{X}.{Y}.{Z}` with the baseline `{X}.{Y}.{Z}` makes `hotfix/1.2.3` compare with `1.2.3`). Mandatory.
- `allowedLevel`: `patch`, `minor` or `major`. Mandatory.
- `milestones`: optional list of `<milestone>` entries, each with a `pattern` (a regular expression the whole milestone must match) and an `allowedLevel`. Every entry that matches applies: the allowed level becomes the highest of the rule's and the matching entries', so the order of the entries does not matter and a milestone never lowers the level. E.g. on `release/{X}.{Y}.x` an entry `\d+\.\d+\.0` with `minor` lets a change planned for the next minor release through. Both elements are mandatory; an invalid entry fails the build with a message naming the rule and the entry's position.
- `majorMilestone`: optional regular expression, a shorthand for one more `milestones` entry with `major`.
- The milestone is read only for a rule with an entry above its level. `check` logs the milestone, and the pattern of the entry that raised the level (the first of them when several give the highest level):

  ```
  [INFO] Branch rules: base branch master (GITHUB_BASE_REF) matches the rule *, milestone 2.0.0 (the event file) matching \d+\.0\.0: baseline [0,), allowed level major.
  ```

  ```xml
  <branchRule>
      <branch>release/{X}.{Y}.x</branch>
      <baseline>[{X}.{Y},{X}.{Y+1})</baseline>
      <allowedLevel>patch</allowedLevel>
      <milestones>
          <milestone>
              <pattern>\d+\.\d+\.0</pattern>
              <allowedLevel>minor</allowedLevel>
          </milestone>
      </milestones>
  </branchRule>
  ```
- `skip`: `true` skips the check on the branches the rule matches, e.g. `dependabot/*` or `docs/*`, which would otherwise fall through to the `*` rule. The base branch of a pull request is its target, so such a rule matches pushes to these branches, not pull requests from them into `master`; to skip those, add a `sourceBranch`:

  ```xml
  <branchRule>
      <branch>*</branch>
      <sourceBranch>dependabot/*</sourceBranch>
      <skip>true</skip>   <!-- Dependabot's pull requests, into any branch: no check -->
  </branchRule>
  ```

  Such a rule has only a `branch` and possibly a `sourceBranch`; a `baseline`, `allowedLevel`, `milestones` or `majorMilestone` next to it is an error. `check` logs `Skipped: the branch rule 'dependabot/*' matches the base branch dependabot/maven/foo (GITHUB_BASE_REF).` and does nothing else. An explicit `baselineVersion` or `baseline` wins over it, as over a derived baseline: the check then runs, and `check` logs that it does.
- Configured rules replace the defaults; keep a `*` rule last for the branches no other rule matches. A rule that is invalid (a missing element, an unknown placeholder, `{Y}` or `{Z}` in the baseline without it in the branch) fails the build with a message naming it, even when nothing is derived.

`check` logs where the inputs came from, the rule that matched and what it derived:

```
[INFO] Branch rules: base branch release/1.1.x (GITHUB_BASE_REF) matches the rule release/{X}.{Y}.x: baseline [1.1,1.2), allowed level patch.
[INFO] Baseline: 1.1.3, the highest release in [1.1,1.2).
```

- Explicit `baselineVersion` or `baseline` win over the derived baseline, explicit `allowedLevel` or `targetVersion` over the derived level; `check` logs which one won.
- With a baseline in initial development (`0.y.z`, e.g. `[0,)` resolves to `0.3.1`), a rule's `minor` allows major changes (`zeroMajorAllowsBreaking`); `patch`, e.g. on `release/0.3.x`, stays patch.
- A base branch that no rule matches derives nothing, and so does a build without a base branch (a tag build, a GitHub event other than a pull request or push); `check` then runs as without the rules, which skips it unless a baseline is set.
- Without `baseBranch` and `ci` nothing is derived and the CI's environment is not read.

## Ignores

An accepted change, for example a default changed on purpose. Ignored changes are reported but do not count; an ignore that matches nothing warns, so stale ones get removed.

```xml
<configuration>
    <ignores>
        <ignore>
            <subject>scan.threads</subject>
            <key>default</key>
            <justification>The old default overloaded CI runners (#123).</justification>
            <until>2.0.0</until>
        </ignore>
    </ignores>
</configuration>
```

- `subject`: `plugin`, a goal or `goal.param`; `*` is a wildcard (e.g. `report.*`). A line of an [extra section](contract-file.md#extra-sections) is `<section> <name>`, e.g. `pattern Generic Secret` or `pattern AWS *`; a goal or parameter subject never matches it.
- `key`: the attribute (`default`, `type`, `property`, ...); empty for any.
- `justification`: mandatory.
- `until`: optional; the ignore counts only while the baseline is older than this version, mirroring `since` of a [behavior change](#behavior-changes). Set it to the release that makes the change: once that release is the baseline, the change is no longer in the comparison, and the ignore cannot hide a later change of the same attribute. An expired ignore does not count and warns (`Expired <ignore> scan.threads key default: baseline 2.0.0 is not older than until 2.0.0; remove it.`) instead of warning as unused. With a local `baseline` file the version is unknown, so the ignore counts. A value that does not start with a digit is an error.

## Behavior changes

`check` sees only what `plugin.xml` declares. When a goal or parameter keeps its declaration but behaves differently (`failOnError=true` now also fails on warnings, a default computed in Java changes), the descriptor is identical and nothing is reported. Two ways to cover it:

**Declare it.** Add a `<behaviorChange>` with the change:

```xml
<configuration>
    <behaviorChanges>
        <behaviorChange>
            <subject>scan.failOnError</subject>      <!-- plugin, a goal, or goal.parameter -->
            <since>2.0.0</since>                     <!-- first version with the new behavior -->
            <level>major</level>                     <!-- patch, minor or major; default major -->
            <description>Also fails on warnings (#456).</description>
        </behaviorChange>
    </behaviorChanges>
</configuration>
```

It counts like a detected change as long as the baseline is older than `since`, so it can stay in the POM after the release. With a local `baseline` file the baseline version is unknown, so every declaration counts. `subject`, `since` and `description` are mandatory; an unknown subject warns.

**Test it.** Declarations depend on the author noticing. Integration tests that assert the exact outcome per parameter value (exit code, files written, log lines), e.g. with [itf](https://github.com/khmarbaise/maven-it-extension), catch the change the author did not notice: the test breaks, and updating it is the moment to add the `<behaviorChange>`.

## Nested configuration

pinkypromise does not read the fields of parameter types such as facepalm's `<patterns>`: which of them the POM can set, and how, is decided by Maven's configurator and by the plugin's own converters, and guessing it would mean emulating Maven. The contract covers what `plugin.xml` declares and the constants of enum parameters.

To have nested configuration compared, write it from the plugin's own build as an [extra section](contract-file.md#extra-sections), e.g. `META-INF/pinkypromise/extra/pattern-field.txt` with one line per field users set. The section is then the plugin author's claim, compared like any other section. For a change the contract cannot show, declare a [behavior change](#behavior-changes).

## Reports

`check` logs which contract of the baseline it read (`Baseline contract: META-INF/pinkypromise/plugin-contract.txt in ...jar.`), that it reused the contract `embed` wrote in this build (`Current contract: META-INF/pinkypromise/plugin-contract.txt, embedded in this build.`), the [extra sections](contract-file.md#extra-sections) it compares (`Extra sections compared: pattern.`), one line per change, and a `Not comparable with ...` line for the keys only one of the contracts can have (see [Embedded contract](contract-file.md#embedded-contract)); it writes `pinkypromise-report.md` and `pinkypromise-report.json` to `outputDirectory`. On GitHub Actions the Markdown report is appended to the job summary.

After the verdict, `check` suggests the next version: the baseline version raised by the level the changes need, from its numeric `X.Y.Z` (qualifiers dropped, missing parts 0). None or patch gives `X.Y.(Z+1)`, minor `X.(Y+1).0`, major `(X+1).0.0`; below 1.0.0 with `zeroMajorAllowsBreaking`, major gives `0.(Y+1).0`. It is logged (`Next version: 1.3.0.`), written below the verdict in the Markdown report, and as `nextVersion` in the JSON report. With a local `baseline` and no exact `baselineVersion` the baseline version is unknown, so there is no next version: no line and no `nextVersion` field.

`compare` logs and writes the same, with `Old contract: ...` and `New contract: ...` instead of the baseline line, and without a next version, as its two files have no versions; it prints no annotations, as its files are not the committed contract file of a checkout.

On GitHub Actions a violation is also printed as annotations: one for the verdict and one per change that needs more than allowed, at its line of the committed contract file when the line is there, so it shows in the pull request diff. They are errors, or warnings with `failOnViolation=false`. GitHub shows only the first annotations of a step, so the verdict comes first.

```
::error title=Plugin contract::Needs a major release, but the target version allows only minor changes.
::error file=src/main/contract/plugin-contract.txt,line=5,title=Plugin contract (major)::param greet.name: property changed from name to greet.name (builds that set -Dname are silently ignored)
```

```
[INFO] Plugin contract compared with 1.1.1: 1 change(s).
[ERROR] [minor] param scan.failOnScanError: added (new param)
[ERROR] Needs a minor release, but the target version allows only patch changes.
[INFO] Next version: 1.2.0.
```
