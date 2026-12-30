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
# keys property: type values default
plugin facepalm-maven-plugin goalPrefix=facepalm requiredJavaVersion=17 requiredMavenVersion=3.6.3
...
param scan.patterns type=dev.nichar.facepalm.config.PatternConfig required=false
property scan.patterns.disabledPatterns type=java.util.Set
property scan.patterns.overrides type=java.util.List
...
param scan.scoring type=dev.nichar.facepalm.config.ScoringConfig required=false
property scan.scoring.errorThreshold type=int default=80
...
param scan.scoringStrategy type=dev.nichar.facepalm.engine.ScoringStrategy required=false property=scoring.strategy default=WEIGHTED_QUADRATIC values=AVERAGE,GATEKEEPER,GEOMETRIC,ROOT_MEAN_SQUARE,WEIGHTED_QUADRATIC
...
```

Apart from comments and the parts that need the plugin's classes ([enum constants](#enum-constants) and [properties of parameter types](#properties-of-parameter-types)), it equals the committed contract file. The `# keys <kind>:` comment lines declare which kinds of lines and which keys the contract can carry. A contract without them (a `plugin.xml`, or a file written by `dump`) carries the keys listed above. Contract parts that only pinkypromise can know are new keys (such as `values`) or new kinds of lines. Parts only the plugin's own build knows are [extra sections](#extra-sections).

### Enum constants

`plugin.xml` names the type of an enum parameter, not its constants. `embed` (and `check`, for the current build) loads the type from the project's classes and runtime dependencies (`requiresDependencyResolution = runtime`) and writes its constants, sorted and comma-separated, as the key `values` at the end of the parameter line. An enum without constants has `values=""`.

- The class loader sees only the project's runtime class path and the JDK, not pinkypromise's classes, and it is closed after use. Maven's API, which is `provided` and so not on the runtime class path, is asked only for classes the class path does not have, so that Mojo classes load; its types are never part of the contract.
- The enum is loaded without being initialized: its constants are read from its fields, so no code of the plugin runs.
- JDK types (e.g. `java.util.concurrent.TimeUnit`), primitives, arrays and non-enum types get no `values`, so the contract does not depend on the JDK that builds it.
- A nested enum may be written with dots (`a.b.Outer.Inner`) or as its binary name (`a.b.Outer$Inner`).
- A type that cannot be loaded (e.g. one of its public fields needs a `provided` dependency) is warned about once and gets no `values`; the build does not fail.

`dump` does not write `values`, so the committed file keeps facepalm's format (see [Format compatibility](#format-compatibility)), and `verify-dump` does not need the project's classes.

### Properties of parameter types

`plugin.xml` gives the type of a parameter such as facepalm's `scan.patterns` (`dev.nichar.facepalm.config.PatternConfig`), not the child elements a POM sets in it (`<patterns><overrides>...`). Renaming one breaks those POMs. So `embed` (and `check`, for the current build) walks the type of each parameter and writes one `property` line per settable property, right after the parameter line, depth first and sorted by name on each level:

```
param scan.patterns type=dev.nichar.facepalm.config.PatternConfig required=false
property scan.patterns.disabledPatterns type=java.util.Set
property scan.patterns.overrides type=java.util.List
property scan.patterns.overrides.name type=java.lang.String
property scan.patterns.overrides.strategy type=dev.nichar.facepalm.engine.ScoringStrategy values=AVERAGE,GATEKEEPER
param scan.scoring type=dev.nichar.facepalm.config.ScoringConfig required=false
property scan.scoring.errorThreshold type=int default=80
property scan.scoring.failOnError type=boolean default=true
property scan.scoring.strategy type=dev.nichar.facepalm.engine.ScoringStrategy values=AVERAGE,GATEKEEPER default=WEIGHTED_QUADRATIC
```

A property is found the way Maven's configurator (Eclipse Sisu) resolves a child element `<name>`:

- A public `set<Name>` or `add<Name>` method with one parameter, or a field of any visibility, declared by the type or one of its superclasses. Its type is that of the setter, else the adder, else the field; among overloaded setters, the first parameter type by name.
- Static, final, transient and synthetic fields are left out. Maven does not set static fields; final and transient fields hold state the plugin computes, such as facepalm's `activePatterns`, not configuration.
- A property line carries the raw `type` and, for an enum of the class path, its constants as `values`, as a parameter does, and its `default` (see [Defaults of properties](#defaults-of-properties)).

What is walked:

- A type of the project's class path (a bean). JDK types, enums, primitives, annotations and Maven's own types are not.
- The element type of a collection, from its generic type argument (`List<CustomPattern>`; a wildcard or type variable stands for its bound), and the component type of an array. The element's properties are named after the collection: `scan.patterns.overrides.name`. For a collection parameter, `plugin.xml` gives only `java.util.List`; the element type comes from the parameter's field or setter in the Mojo class, which is why Mojo classes are loaded. A raw collection is not walked.
- Not a `Map` or `Properties`: their child elements are free keys with text values.
- A type already being walked (a cycle, such as a tree node with a list of nodes) is not walked again. The walk stops 8 levels below the parameter, with a warning.

A plugin whose custom converter reads a parameter into another type than the declared one (facepalm's `PatternConfigConverter.Configuration` for `scan.patterns`) maps the parameter to that type with [`configurationTypes`](configuration.md#custom-converters); its properties are then walked from the mapped type, while the `param` line keeps the declared type.

Walking initializes nothing; reading the defaults does. A bean whose properties cannot be read (e.g. a field needs a `provided` dependency) is warned about once and has no property lines; the build does not fail.

Like `values`, `property` lines are only in the embedded contract, never in `dump`'s file, and a baseline without them in its schema compares none: `check` reports `property lines` as not comparable. They are compared as parameters are: added minor, removed (or renamed) major, type by the same compatibility rules, default added, removed or changed major; see [Rules](rules.md).

#### Custom configurators

A goal can declare its own configurator (`@Mojo(configurator = "...")`, `<configurator>` in `plugin.xml`), as facepalm's `scan` does with `comma-separated-configurator`. Its converters may read the POM configuration into other types than the parameter types, so the properties walked from the declared types may not be the ones a POM sets, and a change to the real shape goes unnoticed. pinkypromise cannot see which types a converter reads, as they are in the converter's code. So when `embed` or `check` reads the properties of parameter types, it logs one warning per goal that declares a configurator other than Maven's default (`basic`) and has parameters walked as beans (a type of the class path, or a collection or array of one), naming them:

```
[WARNING] Goal scan uses the custom configurator comma-separated-configurator, so the properties of scan.evaluators, scan.patterns, scan.postProcessing may not match the POM configuration: map the type its converter reads with <configurationTypes>.
```

A goal whose parameters are all scalars, enums, maps or JDK types is not warned about, and neither is a parameter mapped in `<configurationTypes>` to the type its converter reads. The configurator is not part of the contract: it is not written to any contract file, and changing it is not a change.

#### Defaults of properties

The default of a property is not in `plugin.xml` either: it is a field initializer or constructor code, such as facepalm's `errorThreshold = 80`. Maven creates a bean with its no-arg constructor and sets only the child elements the POM has, so whatever the bean holds after its constructor is the default of every other property, and changing it changes builds that rely on it. So `embed` (and `check`) creates each walked bean once with its no-arg constructor (of any visibility) and writes the initial value of each property as `default`:

- The value is that of the property's field; for a property without a field (setter only), that of its getter `get<Name>` or `is<Name>` without parameters, of any visibility.
- It is written as a POM sets it: a string, character, boolean or JDK number as its text (`80`, `0.5`, `true`), an enum constant by its name, a `File` or `Path` as written, with `/` as the separator on every OS (`target/facepalm`).
- A list or an array of such values is comma-separated in order (`test,mock,spec`), as Maven splits a comma-separated value for a collection. Any other collection, such as a `Set`, is sorted, since its iteration order is not part of its value and changes between runs for `Set.of`. A value with a comma in it is not escaped.
- `null` has no `default` key; an empty string or an empty collection is `default=""`. So `default=""` to no `default` is a change.
- A map, a bean, a collection with a `null` or another non-scalar element, and a text with a line break have no `default`. A nested bean's properties get the defaults of a new instance of their own type, the way Maven creates it when the POM sets the bean.

Unlike everything else in the contract, this runs code of the plugin: the static initializers and constructors of its beans (and of what they use), and the getters of setter-only properties, while `embed` and `check` run. They run with the thread context class loader set to the project's class loader, which is restored afterwards. A bean that is abstract, has no no-arg constructor, or whose constructor or static initializer throws is skipped with one warning, and its properties have no `default`; so is a getter that throws. The build never fails for it:

```
[WARNING] Cannot create dev.nichar.facepalm.config.PostProcessorConfig with its no-arg constructor, so the defaults of its properties are not in the contract: java.lang.NoSuchMethodException: it has no no-arg constructor
```

A default computed from the environment, such as facepalm's `threads = Runtime.getRuntime().availableProcessors()` or an absolute path, differs between the machine that built the release and the one that runs `check`. Accept it with an [`<ignore>`](configuration.md#ignores) on `<key>default</key>`.

A baseline embedded before defaults were (its schema reads `# keys property: type values`) compares its property lines but not their defaults: `check` reports `property key default` as not comparable.

A key or kind of line that only one of the two contracts can carry is not compared, since its absence from the other one says nothing: a baseline released before the plugin used `embed`, or embedded by an older pinkypromise, cannot have it. `check` reports such keys once, not as added or removed:

```
[INFO] Not comparable with 1.0.0, as only one of the contracts can have them: param key default.
```

The Markdown report repeats the line, and the JSON report lists them in `notComparable`. A key that neither contract declares (e.g. a hand-written one) is still compared, and is major.

## Extra sections

Part of a plugin's contract is not in `plugin.xml`: the rule ids in its reports, the fields of an output file, the options of a CLI. The build can write such a part as an extra section: a file `<section>.txt` in `${project.build.outputDirectory}/META-INF/pinkypromise/extra/` (the `sectionsDirectory` of `check`), so it is packaged into the JAR next to the embedded contract. `check` compares each section with the same section in the baseline JAR.

```
# Pattern names of facepalm-maven-plugin, the rule ids in its reports. Written by ContractSectionsTest.
pattern "AWS Access Key"
pattern "AWS Secret Key"
pattern JWT
```

- The file name is the section name: lower-case letters and digits, starting with a letter, with single hyphens between them (`pattern`, `report-field`, `cli-option`). `plugin`, `goal`, `param` and `property` are taken. Only `.txt` files directly in the directory are sections; other files and subdirectories are left out.
- Every line is `<section> <name> key=value...` in the contract file format: the first word is the section name, then the name of the line, then optional attributes. A name or value with whitespace or quotes is quoted (`"AWS Access Key"`), a quote inside escaped with a backslash. Lines starting with `#` and blank lines are comments; the order of lines does not matter.
- The name identifies the line and is unique in its section. So a line whose attributes differ is changed, and a line with another name is a removed and an added line.
- Rules: a line added is minor; a line removed, or an attribute added, removed or changed, is major (see [Rules](rules.md)). Put into a section only what users depend on: a pattern's name that suppressions and SARIF consumers use, not its risk score that is tuned in every release.
- An `<ignore>` matches a section line by `<section> <name>`, e.g. `<subject>pattern AWS *</subject>`; see [Ignores](configuration.md#ignores).
- A section that only one of the two has is not compared: a baseline released before the build wrote it, a `plugin.xml` or contract file baseline, or a section the build stopped writing. It is listed once as not comparable (`section pattern`), not as added or removed. A section of the baseline that the build did not write also warns, since the step that writes it may have been skipped (`-DskipTests`): `Extra section pattern of the baseline is not in ..., so it is not compared.`
- Reports show section lines like the others: `[major] pattern Generic Secret: removed (removed; users that rely on it break)`. In the JSON report, `kind` is the section name and `name` the line's name.
- With another `sectionsDirectory`, make sure the files still end up at `META-INF/pinkypromise/extra/` in the JAR, where `check` looks in the baseline.

A test is the natural writer: it runs after `process-classes` and before `package`, so the files go into the JAR, and it sees the plugin's classes. For facepalm's pattern names:

```java
class ContractSectionsTest {

    @Test
    void writesThePatternNames() throws IOException {
        Path dir = Files.createDirectories(Path.of("target/classes/META-INF/pinkypromise/extra"));
        String lines = SecretPatternRegistry.DEFAULT_PATTERNS.stream()
            .map(pattern -> "pattern \"" + pattern.getName().replace("\"", "\\\"") + "\"\n")
            .sorted()
            .collect(Collectors.joining());
        Files.writeString(dir.resolve("pattern.txt"), lines);
    }
}
```

Quoting every name is fine: `"JWT"` and `JWT` are the same name. The same way, facepalm could write `report-field.txt` with the fields of `facepalm-findings.json` (`report-field finalSeverity`, `report-field adjustments`, ...) from its JSON writer's model, and `cli-option.txt` with its CLI options and the parameter each maps to (`cli-option --threads parameter=threads`), so a renamed option is major, as a renamed `-D` property is.

`dump` and `verify-dump` do not cover sections. `dump` runs at `process-classes`, before the tests that write them, and its file must stay in facepalm's format (see [Format compatibility](#format-compatibility)). The sections are generated from code that is reviewed anyway, and `check` compares them with the release, which is what the level depends on. A build that wants them in a reviewed diff can let its test compare the file with a committed copy.

## Format compatibility

The format is the one of facepalm-maven-plugin's former `semver-check.py`, so facepalm's committed `plugin-contract.txt` passes `verify-dump` unchanged. The only additions are `deprecated=true` for deprecated goals and parameters, and the goal keys from `requiresDependencyResolution` on, which appear only for values other than Maven's defaults. Keys and lines that need the plugin's classes, such as `values` and `property` lines with their defaults, are only in the [embedded contract](#embedded-contract): facepalm's committed file has `scan.scoringStrategy` without its constants and `scan.patterns` without its properties, and would otherwise be stale.

## Pull request labels

A removed or changed line in the contract file is a quick signal for reviewers. This repository's `contract-label.yaml` labels such pull requests `breaking`; it is coarser than the [rules](rules.md) (an `Integer` → `int` type change is a patch, a deprecation minor), so treat the label as a hint and the `check` report as the verdict.
