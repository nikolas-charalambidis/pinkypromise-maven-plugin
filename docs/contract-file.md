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

The file is also a valid baseline: `-Dpinkypromise.baseline=old-contract.txt`.

## Format compatibility

The format is the one of facepalm-maven-plugin's former `semver-check.py`, so facepalm's committed `plugin-contract.txt` passes `verify-dump` unchanged. The only additions are `deprecated=true` for deprecated goals and parameters, and the goal keys from `requiresDependencyResolution` on, which appear only for values other than Maven's defaults.

## Pull request labels

A removed or changed line in the contract file is a quick signal for reviewers. This repository's `contract-label.yaml` labels such pull requests `breaking`; it is coarser than the [rules](rules.md) (an `Integer` → `int` type change is a patch, a deprecation minor), so treat the label as a hint and the `check` report as the verdict.
