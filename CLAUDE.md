# Claude Code Guide — Pinkypromise Maven Plugin

A Maven plugin for Maven plugin authors (`dev.nichar:pinkypromise-maven-plugin`, goal prefix `pinkypromise`). It compares the user-facing contract of a plugin (goals, parameters, `-D` properties, types, defaults, minimum Java and Maven versions, all read from `META-INF/maven/plugin.xml`) with the last release and tells which SemVer level the change needs. The build fails when that level exceeds what the target version allows. It replaces facepalm-maven-plugin's `.github/scripts/semver-check.py`.

- Packaging: `maven-plugin`, single module
- Java: 17 (`maven.compiler.release`)
- Runs on Maven 3.6.3 to 4; the build itself needs Maven 3.9+ (enforcer)
- Goals: `check` (`verify`), `dump` (`process-classes`), `verify-dump` (`verify`), `embed` (`process-classes`), `compare` (no phase, `requiresProject = false`)
- DI: Eclipse Sisu, JSR-330 `javax.inject` (NOT `jakarta.inject`)
- No runtime dependencies beyond the Maven API provided by Maven (`report/Json` writes JSON by hand)

## Repository layout

```
src/main/java/dev/nichar/pinkypromise/
  AbstractContractMojo.java  # Shared parameters: project, built plugin.xml (descriptor), skip
  AbstractContractFileMojo.java # Shared contractFile parameter of check, dump and verify-dump
  AbstractDumpMojo.java      # Shared code of dump and verify-dump (contract file header)
  CheckMojo.java             # @Mojo(name="check"): resolves the baseline, compares, reports, fails on violation
  DumpMojo.java              # @Mojo(name="dump"): writes the committed contract file
  VerifyDumpMojo.java        # @Mojo(name="verify-dump"): fails when the committed contract file is stale
  EmbedMojo.java             # @Mojo(name="embed"): writes the contract into the JAR (META-INF/pinkypromise/plugin-contract.txt)
  CompareMojo.java           # @Mojo(name="compare"): compares two files (contract, plugin.xml, JAR) without a project
  ContractFiles.java         # Reads a contract file, plugin.xml or JAR given to check (baseline) or compare
  ReportOutput.java          # Logs and writes the Report of check and compare (Markdown, JSON, job summary)
  Ignore.java                # <ignore>: accepted change with a mandatory justification
  BehaviorChange.java        # <behaviorChange>: declared change the descriptor cannot show
  ConfigurationType.java     # <configurationType>: the type a custom converter reads a parameter into
  contract/                  # The model (Contract, Entry, Kind, Schema), the parser of plugin.xml and of the
                             # embedded contract (DescriptorReader), the committed file format (ContractFormat), and
                             # the parts that need the plugin's classes (ClassReader: enum constants, and
                             # PropertyReader: the settable properties of parameter types as `property` lines, with
                             # their initial values as `default` from DefaultReader, which creates the beans, read
                             # through ProjectClasses, a class loader over the project's runtime class path), and the
                             # extra sections the build writes (Sections, read from a directory or a JAR; a section is
                             # a Kind)
  compare/                   # The rules: ContractComparator, TypeCompatibility, Versions, Level, Change
  report/                    # Report (console, Markdown, JSON) and Json
  branch/                    # Branch rules: BranchRule (<branchRule> bean), BranchRules (base branch + milestone
                             # to baseline + allowed level), Inputs and Ci (base branch and milestone from a CI), EventJson
src/main/contract/plugin-contract.txt  # This plugin's own committed contract (dogfooding)
src/test/java                # Unit tests (JUnit 5, AssertJ)
src/test/resources/facepalm  # facepalm's plugin.xml and committed dump: format parity test (DescriptorReaderTest)
src/test/resources-its       # Integration test projects driven by itf-jupiter-extension
pom.xml, pmd-ruleset.xml, eclipse.xml, license.header, REUSE.toml
```

## Common commands

| Task | Command |
|------|---------|
| Full build + ITs + quality gates | `mvn clean verify` |
| Apply formatting (Spotless / Eclipse style) | `mvn spotless:apply` |
| Check formatting only | `mvn spotless:check` |
| Run unit tests | `mvn test` |
| Run integration tests only | `mvn failsafe:integration-test failsafe:verify` |
| ITs on another Maven (as the compat matrix) | `mvn verify -Dits.maven.home=/path/to/apache-maven-3.6.3` |
| Install without the gates (for the commands below) | `mvn install -DskipTests -Dspotless.check.skip -Dpmd.skip -Dcpd.skip -Djacoco.skip -DskipITs -Dfacepalm.skip` |
| Regenerate this plugin's contract file | `mvn dev.nichar:pinkypromise-maven-plugin:0.0.0-SNAPSHOT:dump` (after the install) |
| Check the contract file is current | `mvn dev.nichar:pinkypromise-maven-plugin:0.0.0-SNAPSHOT:verify-dump` (after the install) |
| Compare with a release | `mvn dev.nichar:pinkypromise-maven-plugin:0.0.0-SNAPSHOT:check -Dpinkypromise.baselineVersion=X.Y.Z -Dpinkypromise.allowedLevel=minor` (after the install) |

The plugin cannot be declared in its own `pom.xml`, so it runs on itself by coordinates after an install; `0.0.0-SNAPSHOT` is the `${revision}` default. The `pinkypromise:` prefix does not resolve in this repository.

Do **not** invoke `mvn deploy` or `mvn release:*` locally — releases are driven by `.github/workflows/deploy.yaml`.

## Code style and quality gates

The `verify` phase enforces **all** of these. A change is not done until `mvn clean verify` is green.

- **Spotless** with the Eclipse formatter (`eclipse.xml`) and the license header in `license.header`. Run `mvn spotless:apply` before committing.
- **License header** on every Java file:
  ```java
  /*
   * SPDX-License-Identifier: Apache-2.0
   * Copyright 2026 Nikolas Charalambidis
   */
  ```
- **PMD** with `pmd-ruleset.xml`, and **CPD** (copy-paste).
- **JaCoCo**: `jacoco:check` fails below the configured coverage; keep coverage from regressing.
- **facepalm** secret scan (`facepalm:scan`, the released facepalm-maven-plugin).
- **REUSE**: every file has an SPDX header or is covered by `REUSE.toml` (CI job `REUSE Compliance`; locally `reuse lint`).

## Conventions specific to this codebase

- **The rules are the product.** They live in `compare/ContractComparator` (its class Javadoc lists them) and `compare/TypeCompatibility`, and in the [Rules](docs/rules.md) table. Change both together, with a unit test in `ContractComparatorTest` per rule. When in doubt, a change is major.
- **Regenerate `src/main/contract/plugin-contract.txt` after every Mojo change** (new, removed or renamed goal or parameter, property, default, type, phase). `verify-dump` in CI fails on a stale file. A removed or changed line labels the PR `breaking` (`contract-label.yaml`).
- **Parameters** are documented in the [Parameters](docs/configuration.md#parameters) table; keep it in sync with the Mojos and the contract file.
- **Format parity with facepalm's `semver-check.py`.** `ContractFormat` writes the same lines, so facepalm's committed `plugin-contract.txt` passes `verify-dump` unchanged (the additions, `deprecated=true` and goal attributes such as `requiresDependencyResolution`, appear only for non-default values). Keys and lines that need the plugin's classes (`values`, the enum constants, and `property` lines, the properties of parameter types) go only into the embedded contract (`embed`), never into `dump`'s file. Extra sections are separate files (`META-INF/pinkypromise/extra/<section>.txt`), never part of the contract file or the embedded contract. `DescriptorReaderTest` checks this against `src/test/resources/facepalm/`; do not change the format without keeping that test green.
- **Use `Locale.ROOT` in every `String.format`, `toLowerCase` and `toUpperCase` call.**
- **JSR-330 only.** Use `javax.inject.@Inject` / `@Named`. Switching to `jakarta.inject` silently breaks Sisu wiring.
- **Maven 3.6.3 compatibility.** Only use Maven and resolver APIs that exist in 3.6.3 (e.g. `org.eclipse.aether.RepositorySystem`, `MavenSession#getRepositorySession`). The `compat` matrix in `build.yaml` runs the integration tests on 3.6.3, 3.9 and 4; check it is green.
- **No runtime dependencies.** Everything the plugin needs at runtime is provided by Maven; add none without a strong reason.
- **Every static field (final or not) has a Javadoc comment** describing its purpose.
- **Logging** through `getLog()`, never `System.out`. The one exception: `CheckMojo` prints GitHub annotations to the process's standard output (`FileDescriptor.out`), because workflow commands must start the line and Maven 4 prefixes plugin `System.out` with `[INFO] [stdout]`. The `check_prints_github_annotations` IT guards this on every Maven version.

## Testing approach

- Unit tests: JUnit 5 + AssertJ, in `src/test/java`, one test class per production class where it makes sense.
- Integration tests: `itf-jupiter-extension` spawns real Maven builds against fixture projects under `src/test/resources-its/dev/nichar/pinkypromise/<IT class>/`. Fixtures are filtered so `${project.version}` resolves to the version under test — keep `<filtering>true</filtering>` intact. `-Dits.maven.home` selects the Maven they run on.
- `CompareIT` runs `compare` without a project: itf always reads the `pom.xml` of the directory it ran Maven in, so this test starts the Maven of `maven.home` itself in a directory without one, with a local repository copied from `target/itf-repo` and the version from the `its.plugin.version` system property (failsafe).
- A behavior change of a goal (exit code, files written, log lines) needs an integration test that asserts it.

## Commit messages

One Conventional Commits subject line (`feat:`, `fix:`, `perf:`, `refactor:`, `test:`, `docs:`, `build:`, `ci:`, `chore:`; optional scope, `!` for breaking), no body, no AI attribution, no `Co-Authored-By` lines. PR titles follow the same format (checked by `pr-title.yaml`), because a squash merge uses the title as the commit subject and the release notes are grouped by it (`pr-labels.yaml`, `.github/release.yml`).

## Branching and release

- Default branch: `master` (next minor/major). Maintenance lines live on `release/X.Y.x` (patch releases only). Work branches: `feature/<name>`, `bugfix/<issue>/<name>`.
- `pom.xml` uses the CI-friendly placeholder `<version>${revision}</version>` (default `0.0.0-SNAPSHOT`); `flatten-maven-plugin` resolves it in the installed/deployed POM. Never write a concrete version into `pom.xml`.
- `master` rejects merge commits (linear history). Forwarding is automated by `forward.yaml` (GitHub App token, secrets `FORWARD_APP_ID` / `FORWARD_APP_PRIVATE_KEY`) and chains one line at a time: each `release/X.Y.x` forwards to the next higher existing `release/X.Y.x`, or to `master` when there is none. For every PR merged into a release branch it cherry-picks with `-x` onto `forward/<pr>-to-<line>` and opens a `[Forward <target>] <title>` PR carrying the source PR's `Fixes #N` lines; merge it with Rebase and merge, which triggers the next hop. Never `git merge` into `master`. `[no-forward]` in a commit message skips forwarding to all newer lines.
- The release workflow (`deploy.yaml`, manual dispatch on the chosen branch) derives the version from the latest reachable `vX.Y.Z` tag plus the bump type, runs `mvn -P release clean verify -Dgpg.skip` without secrets, then `mvn -P release,central deploy -DskipTests` (`release` profile: sources/javadoc jars, CycloneDX SBOM, GPG signing; `central` profile: upload to the Central Portal via `central-publishing-maven-plugin`, `autoPublish=false`; secrets `CENTRAL_TOKEN_USERNAME`, `CENTRAL_TOKEN_PASSWORD`, `GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`), pushes only the signed `v<version>` tag — no commits — attests build provenance, creates the GitHub Release and, for the highest version, has the App open a `docs: use version <version>` PR into `master` for the README usage snippet (merge after publishing in the Portal). Releases run only from `master` (minor/major) and `release/X.Y.x` (patch, `X.Y.*` only); runs are serialized (`concurrency: release`).
- `build.yaml` runs on pushes/PRs to `master` and `release/**`: job `CI / Verify` (`mvn clean verify`, then install and `verify-dump` on this repository), the `compat` matrix (JDK 17/21/25, Maven 3.6.3/3.9/4, Linux/Windows/macOS) and `REUSE Compliance`.
- `semver.yaml` runs `pinkypromise:check -Dpinkypromise.ci=github` on every PR; the default branch rules derive the latest release of its line as a baseline range (`[X.Y,X.(Y+1))` on `release/X.Y.x`, `[0,)` on `master`; allowed level: patch on `release/X.Y.x`, minor on `master`, major with an `X.0.0` milestone). It only warns for now and is not a required check; before the first release the range is empty and the check is skipped.
- Dependabot (`.github/dependabot.yml`): GitHub Actions bumps target `master` until the first `release/X.Y.x` line exists, then the newest release line (forwarded to `master`); Maven bumps target `master`. Update the actions `target-branch` when a new release line is created.
- Suggested rulesets for `master` and `release/**`: changes only via PR (squash or rebase), required checks `CI / Verify` and `Workflow Lint`, linear history, no force pushes or deletions; `v*` tags cannot be moved or deleted.

## What to avoid

- Adding new top-level Maven modules — this is intentionally a single-module plugin (a core library for a Revapi extension may come later).
- Changing a Mojo without regenerating `plugin-contract.txt`, or a rule without updating `docs/rules.md`.
- Touching `eclipse.xml` or `pmd-ruleset.xml` to "make Spotless/PMD pass" — fix the code instead.
- Declaring this plugin in its own `pom.xml` — run it by coordinates after an install.

## Useful docs (read before changing related code)

- `README.md` — overview and recommended setup; details live in `docs/`: `configuration.md` (goals, parameters, ignores, behavior changes, reports), `rules.md`, `contract-file.md`, `ci.md`, `faq.md` (incl. limitations), `design-notes.md` (handoff notes of the design session).
- `../facepalm-maven-plugin/.github/scripts/semver-check.py` — the reference implementation of the contract format.
