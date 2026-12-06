# Design notes

Context from the design session held in `facepalm-maven-plugin` on 2026-11-24, kept for the record. The rules as implemented are in [Rules](rules.md); this page keeps the open questions and decisions that led to them.

## Origin

Facepalm issue #338 ("Check SemVer compatibility against the last release automatically", PR #399 into `release/1.1.x`) needed two checks:

1. **Java API:** solved with Revapi (`revapi-maven-plugin` 0.15.1, `revapi-java` 0.28.4, `revapi-reporter-json` 0.5.1). See facepalm's `pom.xml` (`pluginManagement`) and `.github/workflows/semver.yaml`.
2. **Plugin contract:** no tool exists, so facepalm got a Python script, `.github/scripts/semver-check.py` (subcommands `dump` and `compare`). **This plugin replaces its `dump` and `compare` subcommands**; its `revapi` subcommand (the Java API summary) is out of scope. The script is the reference implementation of the MVP; read it at `../facepalm-maven-plugin/.github/scripts/semver-check.py`. The committed dump it produces is `../facepalm-maven-plugin/src/main/contract/plugin-contract.txt`.

Lessons from the Revapi setup in facepalm, useful if a Revapi extension is added later:

- `revapi.filter` loaded but did not narrow the API: internal types reachable from public `@Inject` constructors were still reported. The deprecated `revapi.java` → `filter` → `packages` filter worked.
- `checkDependencies` must be `false`, otherwise dependency APIs (Jackson, Maven) are reported. With unresolved old dependencies, results were silently different (non-deterministic first runs).
- Lombok adds annotations that Revapi reports as `SEMANTIC` `POTENTIALLY_BREAKING`; facepalm counts only `BINARY` and `SOURCE` classifications.

## Contract format (current reference, from semver-check.py)

```
plugin facepalm-maven-plugin goalPrefix=facepalm requiredJavaVersion=17 requiredMavenVersion=3.6.3
goal scan phase=verify requiresProject=true aggregator=false threadSafe=true
param scan.failOnError type=boolean required=false property=failOnError default=true
param scan.skipDirs type=java.util.Set required=false property=skipDirs
```

- One line for the plugin, one per goal, one per **editable** parameter (`<editable>true</editable>`); read-only parameters and descriptions are left out.
- Parameter keys: `alias`, `type`, `required`, `property` (from `${prop}` in `<configuration>`), `expression` (any other text), `default` (the `default-value` attribute).
- Values with whitespace or quotes are quoted.
- Comparison: an added line is minor, a removed or changed line (removed + added) is major.

## Contract rules to design (the core value)

| Change | Proposed level | Open question |
|---|---|---|
| Goal or parameter added | minor | |
| Goal or parameter removed | major | |
| `-D` property renamed or removed | major | |
| Parameter becomes required | major | Required → optional is minor? |
| Type changed | major | `List` ↔ `Set`, `int` ↔ `Integer`, `String` → `File` are invisible in XML config. Allow-list of compatible changes? |
| Default value changed | major | Facepalm's rule: a documented default is contract. Literal vs expression (`${project.build.directory}/x`)? |
| Default phase changed | major? | Affects builds that bind the goal without a phase. |
| `requiredJavaVersion` / `requiredMavenVersion` raised | major | |
| Alias added / removed | minor / major | |
| Parameter deprecated | none or minor | `deprecated` element; maybe warn. |
| Inherited parameter changed | ? | Facepalm's `report` goal inherits `locale`, `outputFormat`, `outputTimestamp`, `siteDirectory` from `maven-reporting-impl`; they change with that dependency. Flag, or offer an ignore? |

## Problems to solve

1. **Contract definition**: the rules above; the value of the plugin is getting them right.
2. **Defaults computed in Java code are invisible.** `plugin.xml` only has the annotation's `defaultValue`. Facepalm's `threads` parameter, for example, has its default computed in code. Document as a known limitation.
3. **Descriptor formats.** Javadoc-tag (old) vs annotation descriptors, different `maven-plugin-plugin` versions, and the Maven 4 descriptor model. Collect fixture pairs per era.
4. **Baseline resolution.** CI-friendly `${revision}` makes the project version `0.0.0-SNAPSHOT`, so the release line is unknown. Options: explicit `baselineVersion`, or the latest release ≤ target from `maven-metadata.xml`, or the latest `vX.Y.*` git tag. First release has no baseline. Offline builds. Resolver API must work on Maven 3.6.3 to 4.
5. **Target version.** Same placeholder problem. Explicit parameter (e.g. `-Dpinkypromise.targetVersion=1.1.2`), or derive the allowed level from the branch (`release/X.Y.x` = patch). Facepalm's workflow derives it from the base branch and the PR milestone (`X.0.0` = major).
6. **Ignores with justification**, for accepted breaks (e.g. a fix that changes a default on purpose).
7. **Out of reach**: documented behavior and output formats (JSON fields, report files). Say so in the docs.
8. **Own compatibility**: Maven 3.6.3, 3.9 and 4 test matrix (facepalm has one in `build.yaml`, job `compat`).

## MVP scope

- Annotation-based descriptors only.
- Editable parameters only.
- `check` with explicit `baselineVersion` and `targetVersion` (or allowed level); baseline resolved from the remote repository.
- `dump` + `verify-dump` (committed contract file).
- Ignores with a mandatory justification.
- Output: console + Markdown summary (for `$GITHUB_STEP_SUMMARY`) + JSON.

Later: a core library with a thin Revapi extension (`ApiAnalyzer` + `ArchiveAnalyzer` reading `plugin.xml` + `DifferenceAnalyzer`, registered in `META-INF/services/org.revapi.ApiAnalyzer`), so Revapi users get it in the same `revapi:check` run. Revapi's last release is from April 2025, so the standalone plugin comes first.

## Decisions so far

- Standalone Maven plugin first; Revapi extension later, sharing a core.
- Name: `pinkypromise-maven-plugin`, goal prefix `pinkypromise`. Chosen over `mojo-contract-maven-plugin`: "Mojo" collides with Modular's Mojo language in search, "contract" with Spring Cloud Contract; the playful name fits the facepalm family. Keep discoverability through the description, GitHub topics (`maven-plugin`, `semver`, `mojo`, `api-compatibility`) and the tagline.
- Name availability on Maven Central and GitHub: free (checked 2026-12-06).
- Facepalm will switch from `semver-check.py` to this plugin once it is released.

## Conventions (carried over from facepalm-maven-plugin)

- Java 17, `maven-plugin` packaging, CI-friendly `<version>${revision}</version>` with `flatten-maven-plugin`; never a concrete version in `pom.xml`.
- `javax.inject` (JSR-330), not `jakarta.inject`: Sisu only sees `javax.inject`.
- `Locale.ROOT` in every `String.format`, `toLowerCase`, `toUpperCase`.
- License header on every Java file (Apache-2.0, SPDX), Spotless with the Eclipse formatter, PMD, JaCoCo, REUSE; copy the setup from facepalm (`eclipse.xml`, `pmd-ruleset.xml`, `license.header`, `REUSE.toml`).
- Integration tests with `itf-jupiter-extension` (fixture projects under `src/test/resources-its`).
- Branching: `master` + `release/X.Y.x`, forwarding and release workflows as in facepalm (`.github/workflows/forward.yaml`, `deploy.yaml`).
- Commit messages: one Conventional Commits subject line, no body, no AI attribution.

## Setup status (2026-12-06)

Done: MVP code, unit tests (incl. the parity test against facepalm's `plugin.xml` and committed dump), itf integration tests, Spotless, PMD + CPD, JaCoCo, REUSE, the facepalm secret scan, the Maven 3.6.3 / 3.9 / 4 compat matrix (`build.yaml`), release profiles (`release`, `central`), GitHub workflows, `LICENSE`, `CLAUDE.md`, a local Git repository. The name is free on Maven Central and GitHub (checked 2026-12-06).

Added after the MVP (2026-12-06): `baselineVersion` as a version range (the highest release in it, from the repository metadata), and GitHub annotations of violations.

Still to do: create the GitHub repository and its secrets, the first release, and the switch of facepalm-maven-plugin from `semver-check.py` to this plugin.

## Research

- [Extending Revapi](https://revapi.org/revapi/0.14.5/extending-revapi.html), [ApiAnalyzer 0.15.1](https://revapi.org/revapi/0.15.1/_attachments/apidocs/org/revapi/ApiAnalyzer.html), [revapi-examples/api-analyzer](https://github.com/revapi/revapi/tree/main/revapi-examples/api-analyzer)
- [plugin:descriptor](https://maven.apache.org/plugin-tools/maven-plugin-plugin/descriptor-mojo.html): generates `plugin.xml`, no comparison with older versions.
- [maveniverse/huginn PR #10](https://github.com/maveniverse/huginn/pull/10): reads plugin descriptors and lists parameters, but does not diff versions.
- Maven 3.9 plugin validation (MNG-7640): checks plugins against best practices, not against their previous release.
