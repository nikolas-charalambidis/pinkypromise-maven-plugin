# Rules

The level each difference between the baseline and the current contract needs, for a release that existing builds must keep working with. The rules are implemented in `ContractComparator` and `TypeCompatibility`; when in doubt, a change is major.

| Change | Level |
|---|---|
| Goal or optional parameter added | minor |
| Required parameter without default (or expression) added | major |
| Goal or parameter removed | major |
| `-D` property added where there was none | minor |
| `-D` property renamed or removed | major |
| Parameter becomes required / optional | major / minor |
| Type: primitive ↔ wrapper, among `List`/`Set`/`Collection` (and implementations), among `Map`s, `int`→`long`, `float`→`double` | patch |
| Any other type change | major |
| Default value or expression added, removed or changed (literal or `${...}`) | major |
| Alias added / removed or changed | minor / major |
| Enum constant (`values`, [embedded contract](contract-file.md#enum-constants) only) added / removed | minor / major, one change per constant |
| Enum constants where there were none / none any more (the type became or stopped being an enum, or could not be loaded) | minor / major |
| Deprecated / undeprecated | minor / patch |
| Default phase changed, aggregator changed, goal prefix changed | major |
| `requiresProject` false → true / true → false | major / minor |
| `threadSafe` changed | minor |
| `requiresDependencyResolution` / `requiresDependencyCollection` widened or newly required / narrowed or dropped (see [Dependency scopes](#dependency-scopes)) | major / minor |
| `requiresOnline` false → true / true → false | major / minor |
| Forked lifecycle (`executePhase`, `executeGoal`, `executeLifecycle`) added, removed or changed | major |
| `inheritedByDefault` changed | major |
| `requiresDirectInvocation` false → true / true → false | major / minor |
| `instantiationStrategy` changed | patch |
| `requiredJavaVersion` / `requiredMavenVersion` raised or newly set / lowered or dropped | major / minor |
| Any other attribute | major |
| [Extra section](contract-file.md#extra-sections) line added | minor |
| Extra section line removed, or an attribute of it added, removed or changed | major |

A key or kind of line that only one of the two contracts can carry, e.g. one a baseline [embedded](contract-file.md#embedded-contract) by an older pinkypromise or read from `plugin.xml` cannot have, is not compared: it is reported once as not comparable with the baseline, not as added or removed. So enum constants, properties and their defaults are compared only with a baseline whose embedded contract has them, and an extra section only with a baseline JAR that has the same section (`section pattern` in the not-comparable list otherwise).

A line of an extra section is identified by its section and its name (the word after the section name), so a renamed line is a removed and an added line.

The needed level of a release is the highest level of its changes that are not ignored, plus its declared [behavior changes](configuration.md#behavior-changes).

A missing goal attribute means Maven's default: `requiresOnline=false`, `inheritedByDefault=true`, `requiresDirectInvocation=false`, `instantiationStrategy=per-lookup`, no dependency resolution or collection. Writing the default explicitly is no change.

## Dependency scopes

A scope of `requiresDependencyResolution` or `requiresDependencyCollection` is the set of artifact scopes Maven resolves for it:

| Scope | Artifact scopes |
|---|---|
| none (not set) | |
| `compile` | compile, system, provided |
| `runtime` | compile, runtime |
| `runtime+system` | compile, system, runtime |
| `compile+runtime` | compile, system, provided, runtime |
| `test` | compile, system, provided, runtime, test |

A scope that includes all artifact scopes of another is wider, so the order is none < `compile` < `compile+runtime` < `test` and none < `runtime` < `runtime+system` < `compile+runtime`. Wider or newly required is major (builds resolve more, get slower and may fail offline), narrower or dropped minor. Scopes that do not include one another (`compile` and `runtime`, `compile` and `runtime+system`) and unknown scopes are major.

## Allowed level

`allowedLevel` sets it directly, and is kept as is. Otherwise it is the step from `baselineVersion` to `targetVersion` (the project version when not set):

| Step | 1.0.0 and above | Below 1.0.0 (`zeroMajorAllowsBreaking`, the default) |
|---|---|---|
| Major (`1.4.2` → `2.0.0`) | major | major |
| Minor (`1.4.2` → `1.5.0`) | minor | major |
| Patch (`1.4.2` → `1.4.3`) | patch | minor |

Qualifiers (`-SNAPSHOT`, `-rc1`) are ignored. A target that is not higher than the baseline is an error.

With the [branch rules](configuration.md#branch-rules), it is the level of the matching rule. Below 1.0.0 with `zeroMajorAllowsBreaking`, `minor` allows major; `patch` (a `release/0.Y.x` line) stays patch.

Below 1.0.0 means a baseline in initial development (major version 0), where SemVer lets anything change at any time. With `zeroMajorAllowsBreaking=false`, such a baseline follows the column of 1.0.0 and above, and the branch rule's level is kept. A local `baseline` file without an exact `baselineVersion` has no version, so it never raises the level.

## Inherited parameters

Inherited parameters (e.g. from `maven-reporting-impl`) are compared like the others; they change when that dependency changes. Accept their changes with an ignore such as `<subject>report.*</subject>`.
