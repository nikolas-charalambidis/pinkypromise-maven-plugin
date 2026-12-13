# Configuration

## Goals

| Goal | Default phase | What it does |
|---|---|---|
| `pinkypromise:check` | `verify` | Compares the built `plugin.xml`, with the constants of enum parameters and the properties of parameter types and their defaults, with the baseline release (its embedded contract, otherwise its `plugin.xml`) and fails when the needed SemVer level exceeds the allowed one. Without a baseline it does nothing. Resolves the runtime dependencies. |
| `pinkypromise:dump` | `process-classes` | Writes the contract as a committed, human-readable file, one line per goal and parameter. See [Contract file](contract-file.md). |
| `pinkypromise:verify-dump` | `verify` | Fails when the committed contract file is stale, so every contract change is a reviewed diff. |
| `pinkypromise:embed` | `process-classes` | Writes the contract, with the constants of enum parameters and the properties of parameter types and their defaults, to `META-INF/pinkypromise/plugin-contract.txt` in the build output, so it is packaged into the JAR and later releases are compared with it. Resolves the runtime dependencies, and creates the beans of parameter types to read their defaults, which runs their constructors. See [Embedded contract](contract-file.md#embedded-contract). |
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
| `baseline` | `pinkypromise.baseline` | check | | Local baseline instead: a plugin JAR (its embedded contract when it has one, otherwise its `plugin.xml`), a `plugin.xml` or a contract file. Needs `allowedLevel`. Useful offline. |
| `targetVersion` | `pinkypromise.targetVersion` | check | project version | Version being released. The allowed level is the step from the baseline (below 1.0.0, a minor step allows major, a patch step minor). Set it when the project version is a CI-friendly placeholder such as `0.0.0-SNAPSHOT`. |
| `allowedLevel` | `pinkypromise.allowedLevel` | check, compare | | `patch`, `minor` or `major`, instead of `targetVersion`. `compare` without it only reports. |
| `policy` | `pinkypromise.policy` | check | | `github`: on a GitHub Actions pull request, derive `baselineVersion` and `allowedLevel` from the base branch and the milestone; see [CI setup](ci.md#github-actions). Explicit `baselineVersion`, `baseline`, `allowedLevel` and `targetVersion` win. |
| `releaseBranch` | `pinkypromise.releaseBranch` | check | `release/X.Y.x` | The release branches of `policy=github`: `X` stands for the major and `Y` for the minor version, every other character is literal. |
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

`embed` takes only `skip`; it always writes to `${project.build.outputDirectory}/META-INF/pinkypromise/plugin-contract.txt`, where `check` looks for it.

`allowedLevel` and `targetVersion` are mutually exclusive. With a local `baseline` the baseline version is unknown, so `allowedLevel` is required.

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
- The reports are those of `check` (see [Reports](#reports)), written to `target/` in the directory Maven runs in. Without `allowedLevel`, the JSON has `"allowed": null` and `"violated": false`, and `level` is the level the change needs.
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
- Versions with a qualifier (`-SNAPSHOT`, `-rc1`, `-beta`) are left out.
- When the allowed level comes from the target version (no `allowedLevel`), only releases lower than the target count. If the range has releases but none is lower, the check fails, as the target is probably wrong.
- A range without a release, e.g. before the first release of a line, skips the check.
- Maven caches remote metadata (daily by default). Run CI with `-U`, so a release published since is seen.

## Ignores

An accepted change, for example a default changed on purpose. Ignored changes are reported but do not count; an ignore that matches nothing warns, so stale ones get removed.

```xml
<configuration>
    <ignores>
        <ignore>
            <subject>scan.threads</subject>
            <key>default</key>
            <justification>The old default overloaded CI runners (#123).</justification>
        </ignore>
    </ignores>
</configuration>
```

- `subject`: `plugin`, a goal or `goal.param`; `*` is a wildcard (e.g. `report.*`). A line of an [extra section](contract-file.md#extra-sections) is `<section> <name>`, e.g. `pattern Generic Secret` or `pattern AWS *`; a goal or parameter subject never matches it.
- `key`: the attribute (`default`, `type`, `property`, ...); empty for any.
- `justification`: mandatory.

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

## Reports

`check` logs which contract of the baseline it read (`Baseline contract: META-INF/pinkypromise/plugin-contract.txt in ...jar.`), the [extra sections](contract-file.md#extra-sections) it compares (`Extra sections compared: pattern.`), one line per change, and a `Not comparable with ...` line for the keys only one of the contracts can have (see [Embedded contract](contract-file.md#embedded-contract)); it writes `pinkypromise-report.md` and `pinkypromise-report.json` to `outputDirectory`. On GitHub Actions the Markdown report is appended to the job summary.

`compare` logs and writes the same, with `Old contract: ...` and `New contract: ...` instead of the baseline line; it prints no annotations, as its files are not the committed contract file of a checkout.

On GitHub Actions a violation is also printed as annotations: one for the verdict and one per change that needs more than allowed, at its line of the committed contract file when the line is there, so it shows in the pull request diff. They are errors, or warnings with `failOnViolation=false`. GitHub shows only the first annotations of a step, so the verdict comes first.

```
::error title=Plugin contract::Needs a major release, but the target version allows only minor changes.
::error file=src/main/contract/plugin-contract.txt,line=5,title=Plugin contract (major)::param greet.name: property changed from name to greet.name (builds that set -Dname are silently ignored)
```

```
[INFO] Plugin contract compared with 1.1.1: 1 change(s).
[ERROR] [minor] param scan.failOnScanError: added (new param)
[ERROR] Needs a minor release, but the target version allows only patch changes.
```
