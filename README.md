# 🤞 Pinkypromise Maven Plugin

[![CI](https://github.com/nikolas-charalambidis/pinkypromise-maven-plugin/actions/workflows/build.yaml/badge.svg?branch=master)](https://github.com/nikolas-charalambidis/pinkypromise-maven-plugin/actions/workflows/build.yaml)
[![Maven Central](https://img.shields.io/maven-central/v/dev.nichar/pinkypromise-maven-plugin)](https://central.sonatype.com/artifact/dev.nichar/pinkypromise-maven-plugin)
[![Java](https://img.shields.io/badge/Java-17%2B-blue)](https://openjdk.org/projects/jdk/17/)
[![License](https://img.shields.io/github/license/nikolas-charalambidis/pinkypromise-maven-plugin)](LICENSE)

[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/nikolas-charalambidis/pinkypromise-maven-plugin/badge)](https://scorecard.dev/viewer/?uri=github.com/nikolas-charalambidis/pinkypromise-maven-plugin)

Semantic versioning for Maven plugins.

Pinkypromise helps Maven plugin authors keep their releases predictable. It compares the contract of a plugin with its last release and reports which SemVer level the change needs, so a patch release stays a patch for everyone who configured the plugin.

---

## What this plugin does

The users of a Maven plugin depend on its goals and parameters rather than its Java classes. That contract is described in `META-INF/maven/plugin.xml`. Pinkypromise reads it from the build and from the baseline release, compares the two, and classifies each difference as patch, minor or major:

- Goals and parameters added or removed
- `-D` properties added, renamed or removed
- Types, defaults and `required` changed
- Default phase, thread safety and other goal attributes changed
- Minimum Java and Maven versions raised or lowered

When the change needs a higher level than the version being released allows, the build fails, or only warns if you prefer.

---

## Why

- A small annotation change, such as a renamed property or a new default, changes the plugin's behavior in every build that uses it.
- Java API tools such as [Revapi](https://revapi.org) and [japicmp](https://github.com/siom79/japicmp) compare classes and do not read `plugin.xml`. Pinkypromise complements them.
- A committed contract file makes every contract change visible in code review.
- Accepted changes and behavior changes the descriptor cannot show are recorded in the POM, each with a justification.

```mermaid
flowchart LR
    A[Change a Mojo] --> B[mvn verify]
    B --> C{pinkypromise:check<br/>vs last release}
    C -- needs more than allowed --> X[Build fails<br/>with the changes listed]
    C -- within the allowed level --> D[Release]
```

---

## Setup

Add it to your plugin's `pom.xml`:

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

Write the contract file once and commit it; `verify-dump` then keeps it current, so contract changes appear in code review:

```sh
mvn process-classes pinkypromise:dump
git add src/main/contract/plugin-contract.txt
```

`embed` packages the contract into the plugin JAR, so later releases are compared with the full contract of this one rather than only its `plugin.xml`, including the constants of enum parameters and the properties of nested parameter types (`<patterns><overrides>...`) with their defaults (field initializers such as `errorThreshold = 80`), read from the type a custom converter reads when it is mapped with [`configurationTypes`](docs/configuration.md#custom-converters); see [Embedded contract](docs/contract-file.md#embedded-contract). Contract parts outside `plugin.xml`, such as rule ids in reports or the fields of an output file, can be written by a test as [extra sections](docs/contract-file.md#extra-sections), which `check` compares too.

In CI, pass the last release and the version being built:

```sh
mvn verify -Dpinkypromise.baselineVersion=1.1.1 -Dpinkypromise.targetVersion=1.1.2
```

`baselineVersion` also takes a range such as `[1.1,1.2)` and then uses the highest release in it. On a maintenance branch, `-Dpinkypromise.allowedLevel=patch` can be used instead of the target version. In CI, `-Dpinkypromise.ci=github` (or `gitlab`, `bitbucket`, `azure`, `jenkins`, `auto`) derives both from the base branch and milestone through [branch rules](docs/configuration.md#branch-rules), `release/X.Y.x` by default; see [CI setup](docs/ci.md). A failing check lists each change with its level, and on GitHub Actions also annotates the changed lines of the contract file:

```
[INFO] Plugin contract compared with 1.1.1: 1 change(s).
[ERROR] [minor] param scan.failOnScanError: added (new param)
[ERROR] Needs a minor release, but the target version allows only patch changes.
```

An intended change can be accepted with an `<ignore>` and a justification, and a behavior change that the descriptor does not show can be declared with a `<behaviorChange>`; see [Configuration](docs/configuration.md).

This repository checks its own contract on every build.

`compare` compares two contracts given as files (contract files, `plugin.xml`s or plugin JARs) without a project or a build, for workflows that must not build the code they look at, such as labeling pull requests from forks; see [Comparing two files](docs/configuration.md#comparing-two-files) and [CI setup](docs/ci.md#labeling-pull-requests).

---

## How it works

```mermaid
flowchart LR
    R[Baseline JAR<br/>from your repositories] --> P1[embedded contract<br/>or plugin.xml]
    T[Your build] --> P2[plugin.xml]
    P1 --> C[Compare<br/>goals, parameters, properties,<br/>types, defaults, versions]
    P2 --> C
    C --> L["Level per change<br/>minus ignores, plus behavior changes"]
    L --> V{Needed level<br/>vs allowed}
    V -- exceeds --> FAIL[Build fails]
    V -- within --> OK[Build passes]
    V -.-> REP["Console, Markdown, JSON,<br/>GitHub job summary"]
```

---

## Scope

Pinkypromise checks what `plugin.xml` declares. It does not compare Java APIs (use Revapi or japicmp for that), and it cannot see a change in behavior behind an unchanged declaration, such as a default computed in Java code. Those can be declared as behavior changes or covered by integration tests; see the [FAQ](docs/faq.md#what-can-it-not-see).

___

## Compatibility

Requires Java 17+ and Maven 3.6.3+. Every pull request runs the integration tests on these combinations:

| OS | JDK (Temurin) | Maven |
|---|---|---|
| Linux | 17, 21, 25 | 3.6.3, 3.9.16, 4.0.0-rc-7 |
| Windows | 17 | 3.9.16 |
| macOS | 17 | 3.9.16 |

___

## Documentation

- [Configuration](docs/configuration.md) - Goals, parameters, ignores, behavior changes and reports.
- [Rules](docs/rules.md) - Which change needs which level, and how the allowed level is derived.
- [Contract file](docs/contract-file.md) - The committed dump and its format.
- [CI setup](docs/ci.md) - Baseline and allowed level in GitHub Actions.
- [FAQ](docs/faq.md) - Why not Revapi, what it cannot see, offline use, and more.
- [Changelog](CHANGELOG.md) - Changes in each release, by category.

___

## License

This project is licensed under the Apache License, Version 2.0 - see the [LICENSE](LICENSE) file for details.

___

## Disclaimer

**IMPORTANT: This software is provided "as is", without warranty of any kind.**  
The rules are a conservative default and may not fit every plugin; review the reported levels. You remain responsible for your version numbers.

## Contributor design documentation

- [Design notes](docs/design-notes.md): origin, open questions, decisions and research of the design session.
