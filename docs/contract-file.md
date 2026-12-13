# Contract file

`pinkypromise:dump` writes the contract of the built `META-INF/maven/plugin.xml` to `src/main/contract/plugin-contract.txt`. Commit it: `pinkypromise:verify-dump` fails when it is stale, so every change to goals, parameters, `-D` properties, types or defaults shows up as a reviewed diff in the pull request.

```
plugin facepalm-maven-plugin goalPrefix=facepalm requiredJavaVersion=17 requiredMavenVersion=3.6.3
goal scan phase=verify requiresProject=true aggregator=false threadSafe=true
param scan.failOnError type=boolean required=false property=failOnError default=true
param scan.skipDirs type=java.util.Set required=false property=skipDirs
```

- One line for the plugin, one per goal, one per **editable** parameter (`<editable>true</editable>`); read-only parameters and descriptions are left out.
- Goals and parameters are sorted by name, so the order of the descriptor does not matter.
- Plugin keys: `goalPrefix`, `requiredJavaVersion`, `requiredMavenVersion`.
- Goal keys: `phase`, `requiresProject`, `aggregator`, `threadSafe`, `requiresDependencyResolution`, `requiresDependencyCollection`, `requiresOnline`, `executePhase`, `executeGoal`, `executeLifecycle`, `inheritedByDefault`, `requiresDirectInvocation`, `instantiationStrategy`, `deprecated`. A key from `requiresDependencyResolution` on is written only when it differs from Maven's default (`requiresOnline=false`, `inheritedByDefault=true`, `requiresDirectInvocation=false`, `instantiationStrategy=per-lookup`, no dependency resolution or collection, no forked lifecycle), and a missing key means the default, so goals with the default values keep the lines of facepalm's format.
- Parameter keys: `alias`, `type`, `required`, `property` (from `${prop}` in `<configuration>`), `expression` (any other text), `default` (the `default-value` attribute), `deprecated`.
- Values with whitespace or quotes, and empty values, are quoted; a quote inside is escaped with a backslash, other backslashes are literal.
- Lines starting with `#` and blank lines are comments; `verify-dump` ignores them and the order of lines.

The file is also a valid baseline: `-Dpinkypromise.baseline=old-contract.txt`. So is an embedded contract.

## Embedded contract

`pinkypromise:embed` (default phase `process-classes`, after `plugin.xml` is generated) writes the same contract lines to `META-INF/pinkypromise/plugin-contract.txt` in the build output, so it is packaged into the plugin JAR. `check` reads it from a baseline JAR when it is there, otherwise the JAR's `META-INF/maven/plugin.xml`; a release built before `embed` was added compares as before.

```
# Plugin contract of facepalm-maven-plugin, embedded by pinkypromise:embed. Do not edit.
# keys plugin: goalPrefix requiredJavaVersion requiredMavenVersion
# keys goal: phase requiresProject aggregator threadSafe deprecated
# keys param: alias type required property expression default deprecated values
plugin facepalm-maven-plugin goalPrefix=facepalm requiredJavaVersion=17 requiredMavenVersion=3.6.3
...
param scan.scoringStrategy type=dev.nichar.facepalm.engine.ScoringStrategy required=false property=scoring.strategy default=WEIGHTED_QUADRATIC values=AVERAGE,GATEKEEPER,GEOMETRIC,ROOT_MEAN_SQUARE,WEIGHTED_QUADRATIC
...
```

Apart from comments and the keys that need the plugin's classes ([enum constants](#enum-constants)), it equals the committed contract file. The `# keys <kind>:` comment lines declare which kinds of lines and which keys the contract can carry. A contract without them (a `plugin.xml`, or a file written by `dump`) carries the keys listed above. Contract parts that only pinkypromise can know are new keys (such as `values`) or new kinds of lines.

### Enum constants

`plugin.xml` names the type of an enum parameter, not its constants. `embed` (and `check`, for the current build) loads the type from the project's classes and runtime dependencies (`requiresDependencyResolution = runtime`) and writes its constants, sorted and comma-separated, as the key `values` at the end of the parameter line. An enum without constants has `values=""`.

- The class loader sees only the project's runtime class path and the JDK, not pinkypromise's or Maven's classes, and it is closed after use.
- The enum is loaded without being initialized: its constants are read from its fields, so no code of the plugin runs.
- JDK types (e.g. `java.util.concurrent.TimeUnit`), primitives, arrays and non-enum types get no `values`, so the contract does not depend on the JDK that builds it.
- A nested enum may be written with dots (`a.b.Outer.Inner`) or as its binary name (`a.b.Outer$Inner`).
- A type that cannot be loaded (e.g. one of its public fields needs a `provided` dependency) is warned about once and gets no `values`; the build does not fail.

`dump` does not write `values`, so the committed file keeps facepalm's format (see [Format compatibility](#format-compatibility)), and `verify-dump` does not need the project's classes.

A key or kind of line that only one of the two contracts can carry is not compared, since its absence from the other one says nothing: a baseline released before the plugin used `embed`, or embedded by an older pinkypromise, cannot have it. `check` reports such keys once, not as added or removed:

```
[INFO] Not comparable with 1.0.0, as only one of the contracts can have them: param key default.
```

The Markdown report repeats the line, and the JSON report lists them in `notComparable`. A key that neither contract declares (e.g. a hand-written one) is still compared, and is major.

## Format compatibility

The format is the one of facepalm-maven-plugin's former `semver-check.py`, so facepalm's committed `plugin-contract.txt` passes `verify-dump` unchanged. The only additions are `deprecated=true` for deprecated goals and parameters, and the goal keys from `requiresDependencyResolution` on, which appear only for values other than Maven's defaults. Keys that need the plugin's classes, such as `values`, are only in the [embedded contract](#embedded-contract): facepalm's committed file has `scan.scoringStrategy` without its constants, and would otherwise be stale.

## Pull request labels

A removed or changed line in the contract file is a quick signal for reviewers. This repository's `contract-label.yaml` labels such pull requests `breaking`; it is coarser than the [rules](rules.md) (an `Integer` → `int` type change is a patch, a deprecation minor), so treat the label as a hint and the `check` report as the verdict.
