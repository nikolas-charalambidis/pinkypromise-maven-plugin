# FAQ

## Why not Revapi or japicmp?

[Revapi](https://revapi.org) and [japicmp](https://github.com/siom79/japicmp) compare class signatures. The contract a Maven plugin's users depend on is somewhere else: in `META-INF/maven/plugin.xml`. Renaming a parameter, changing its `-D` property, making it required or changing its default breaks every build that configures it, and no Java API tool sees it. Use both: a Java API checker for the classes, pinkypromise for the descriptor.

As far as we found, no other tool compares a Maven plugin descriptor with a previous release:

- [plugin:descriptor](https://maven.apache.org/plugin-tools/maven-plugin-plugin/descriptor-mojo.html) generates `plugin.xml`, without comparing it with older versions.
- [maveniverse/huginn PR #10](https://github.com/maveniverse/huginn/pull/10) reads plugin descriptors and lists parameters, but does not diff versions.
- Maven 3.9 plugin validation (MNG-7640) checks plugins against best practices, not against their previous release.

## What can it not see?

- **Behavior behind an unchanged declaration**, unless declared or caught by tests; see [Behavior changes](configuration.md#behavior-changes). This includes defaults computed in Java code: `plugin.xml` only has the annotation's `defaultValue`.
- **Output formats** (JSON fields, report files), pattern or rule names, CLI options: not by themselves. Have a test write them as an [extra section](contract-file.md#extra-sections), or declare their changes as behavior changes.
- **Enum constants and nested properties of a baseline without an embedded contract**: `plugin.xml` has only the type, so constants and the properties of parameter types are compared from the first release built with `embed`, and their defaults from the first release embedded with them; see [Enum constants](contract-file.md#enum-constants) and [Properties of parameter types](contract-file.md#properties-of-parameter-types).
- **Defaults of nested properties that have no textual form, or that the bean cannot show**: a default is read from a bean created with its no-arg constructor, so a bean without one, or whose constructor fails, has none (with a warning), and so does a property whose value is a map, a bean or `null`. Defaults that Maven applies elsewhere (a Mojo's `execute()` filling in `null`) are not seen either. See [Defaults of properties](contract-file.md#defaults-of-properties); declare such changes as [behavior changes](configuration.md#behavior-changes).
- **Defaults computed from the environment**: a nested default such as the number of processors or an absolute path differs between machines and is reported as changed; accept it with an `<ignore>` on `<key>default</key>`.
- **Types that a custom converter reads**: the properties of parameter types are read from the declared type, which a plugin with a custom configurator or converter may not configure at all. Map such a parameter to the type its converter reads with [`configurationTypes`](configuration.md#custom-converters); pinkypromise cannot find that type in the converter's code by itself.
- **Element types the configurator derives at run time**: a raw collection, a collection subclass, or an element chosen with `implementation="..."` in the POM is not walked; only generic type arguments are.
- **Types a custom configurator's converters read**: properties are walked from the declared parameter types. A goal with its own `<configurator>` may read the POM into other types; `embed` and `check` warn about its bean-typed parameters, see [Custom configurators](contract-file.md#custom-configurators).
- **Old descriptors**: only annotation-based descriptors are tested; namespaced (Maven 4) descriptors are read by local element names.

## Does it find the baseline by itself?

Give it a range, and it takes the highest release in it: `-Dpinkypromise.baselineVersion='[1.1,1.2)'`; see [Baseline range](configuration.md#baseline-range). Which range fits a branch follows your branching rules: `-Dpinkypromise.ci=github` (or `gitlab`, `bitbucket`, `azure`, `jenkins`, `auto`) derives the range and the allowed level from the base branch and milestone of a pull request or push, with [branch rules](configuration.md#branch-rules) for `release/X.Y.x` by default and your own in `<branchRules>`; see [CI setup](ci.md). Without a baseline, or with a range that has no release yet, `check` does nothing.

## My project version is `0.0.0-SNAPSHOT` (`${revision}`). What is the allowed level?

The project version is not a real version then. Pass `-Dpinkypromise.targetVersion=1.2.0`, or `-Dpinkypromise.allowedLevel=minor`.

## It runs offline?

With `-Dpinkypromise.baseline=<file>` (a plugin JAR, a `plugin.xml` or a contract file) and `allowedLevel`, nothing is resolved. With `baselineVersion`, a baseline already in the local repository resolves offline too.

## A parameter inherited from a library changed. Is it my break?

For your users, yes: they configure it through your goal. Inherited parameters (e.g. `locale` and `outputFormat` from `maven-reporting-impl`) are compared like your own; accept the change with an [ignore](configuration.md#ignores) such as `<subject>report.*</subject>` and a justification.

## The level is wrong for my change.

Open an issue with the "Wrong level" template: the contract diff, the reported level, the level you expect, and why.
