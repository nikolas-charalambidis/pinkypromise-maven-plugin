/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import dev.nichar.pinkypromise.Ignore;
import dev.nichar.pinkypromise.contract.ClassReader;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.Entry;
import dev.nichar.pinkypromise.contract.Kind;
import dev.nichar.pinkypromise.contract.Schema;
import dev.nichar.pinkypromise.contract.Sections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ContractComparatorTest {

    private static final String BASE = """
                                       plugin demo goalPrefix=demo requiredJavaVersion=17 requiredMavenVersion=3.6.3
                                       goal run phase=verify requiresProject=true aggregator=false threadSafe=true
                                       param run.skip type=boolean required=false property=demo.skip default=false
                                       """;

    private static List<Change> compare(String before, String after, Ignore... ignores) {
        return ContractComparator.compare(ContractFormat.parse(before), ContractFormat.parse(after),
            List.of(ignores));
    }

    private static Level level(String before, String after) {
        return ContractComparator.level(compare(before, after));
    }

    @Test
    void noChange() {
        assertThat(compare(BASE, BASE)).isEmpty();
        assertThat(level(BASE, BASE)).isEqualTo(Level.NONE);
    }

    @Test
    void ignoresOrder() {
        String reordered = """
                           param run.skip type=boolean required=false property=demo.skip default=false
                           plugin demo goalPrefix=demo requiredJavaVersion=17 requiredMavenVersion=3.6.3
                           goal run phase=verify requiresProject=true aggregator=false threadSafe=true
                           """;

        assertThat(compare(BASE, reordered)).isEmpty();
    }

    @ParameterizedTest(name = "{0} -> {1}: {2}")
    @CsvSource(delimiter = '|', value = {
        // Parameters.
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=java.lang.Boolean required=false property=demo.skip default=false|PATCH",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=java.lang.String required=false property=demo.skip default=false|MAJOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=true property=demo.skip default=false|MAJOR",
        "param run.skip type=boolean required=true property=demo.skip default=false"
            + "|param run.skip type=boolean required=false property=demo.skip default=false|MINOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=false property=skip default=false|MAJOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=false default=false|MAJOR",
        "param run.skip type=boolean required=false default=false"
            + "|param run.skip type=boolean required=false property=demo.skip default=false|MINOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=false property=demo.skip default=true|MAJOR",
        "param run.skip type=boolean required=false property=demo.skip"
            + "|param run.skip type=boolean required=false property=demo.skip default=true|MAJOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip alias=noop type=boolean required=false property=demo.skip default=false|MINOR",
        "param run.skip alias=noop type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=false property=demo.skip default=false|MAJOR",
        "param run.skip type=boolean required=false property=demo.skip default=false"
            + "|param run.skip type=boolean required=false property=demo.skip default=false "
            + "deprecated=true|MINOR",
        "param run.skip type=boolean required=false property=demo.skip default=false deprecated=true"
            + "|param run.skip type=boolean required=false property=demo.skip default=false|PATCH",
        "param run.dir type=java.io.File expression=${a}/b|param run.dir type=java.io.File expression=${a}/c|MAJOR",
        "param run.x type=java.util.List<java.lang.String>|param run.x type=java.util.Set|PATCH",
        "param run.x type=int|param run.x type=long|PATCH",
        "param run.x type=long|param run.x type=int|MAJOR",
        "param run.x type=java.lang.String|param run.x type=java.io.File|MAJOR",
        "param run.x type=int|param run.x type=int future=1|MAJOR",
        // Goals.
        "goal run phase=verify|goal run phase=package|MAJOR",
        "goal run phase=verify|goal run|MAJOR",
        "goal run aggregator=false|goal run aggregator=true|MAJOR",
        "goal run requiresProject=false|goal run requiresProject=true|MAJOR",
        "goal run requiresProject=true|goal run requiresProject=false|MINOR",
        "goal run threadSafe=true|goal run threadSafe=false|MINOR",
        "goal run|goal run deprecated=true|MINOR",
        // Dependency resolution and collection scopes: wider or newly required is major, narrower minor.
        "goal run|goal run requiresDependencyResolution=compile|MAJOR",
        "goal run requiresDependencyResolution=compile|goal run|MINOR",
        "goal run requiresDependencyResolution=compile|goal run requiresDependencyResolution=test|MAJOR",
        "goal run requiresDependencyResolution=test|goal run requiresDependencyResolution=compile|MINOR",
        "goal run requiresDependencyResolution=compile|goal run requiresDependencyResolution=compile+runtime|MAJOR",
        "goal run requiresDependencyResolution=compile+runtime|goal run requiresDependencyResolution=compile|MINOR",
        "goal run requiresDependencyResolution=runtime|goal run requiresDependencyResolution=runtime+system|MAJOR",
        "goal run requiresDependencyResolution=runtime+system|goal run requiresDependencyResolution=runtime|MINOR",
        "goal run requiresDependencyResolution=runtime+system"
            + "|goal run requiresDependencyResolution=compile+runtime|MAJOR",
        "goal run requiresDependencyResolution=compile+runtime"
            + "|goal run requiresDependencyResolution=runtime+system|MINOR",
        "goal run requiresDependencyResolution=compile|goal run requiresDependencyResolution=runtime|MAJOR",
        "goal run requiresDependencyResolution=runtime|goal run requiresDependencyResolution=compile|MAJOR",
        "goal run requiresDependencyResolution=compile|goal run requiresDependencyResolution=runtime+system|MAJOR",
        "goal run requiresDependencyResolution=test|goal run requiresDependencyResolution=everything|MAJOR",
        "goal run requiresDependencyResolution=none|goal run|PATCH",
        "goal run requiresDependencyResolution=test|goal run requiresDependencyResolution=TEST|PATCH",
        "goal run|goal run requiresDependencyCollection=test|MAJOR",
        "goal run requiresDependencyCollection=test|goal run|MINOR",
        "goal run requiresDependencyCollection=compile|goal run requiresDependencyCollection=test|MAJOR",
        "goal run requiresDependencyCollection=test|goal run requiresDependencyCollection=runtime|MINOR",
        // Online, forked lifecycle, inheritance, direct invocation, instantiation strategy.
        "goal run|goal run requiresOnline=true|MAJOR",
        "goal run requiresOnline=true|goal run|MINOR",
        "goal run requiresOnline=false|goal run requiresOnline=true|MAJOR",
        "goal run|goal run executePhase=generate-sources|MAJOR",
        "goal run executePhase=generate-sources|goal run|MAJOR",
        "goal run executePhase=generate-sources|goal run executePhase=compile|MAJOR",
        "goal run|goal run executeGoal=prepare|MAJOR",
        "goal run executeGoal=prepare|goal run|MAJOR",
        "goal run executeGoal=prepare|goal run executeGoal=init|MAJOR",
        "goal run executePhase=compile|goal run executePhase=compile executeLifecycle=demo|MAJOR",
        "goal run executePhase=compile executeLifecycle=demo|goal run executePhase=compile|MAJOR",
        "goal run executePhase=compile executeLifecycle=demo|goal run executePhase=compile executeLifecycle=x|MAJOR",
        "goal run|goal run inheritedByDefault=false|MAJOR",
        "goal run inheritedByDefault=false|goal run|MAJOR",
        "goal run|goal run requiresDirectInvocation=true|MAJOR",
        "goal run requiresDirectInvocation=true|goal run|MINOR",
        "goal run|goal run instantiationStrategy=singleton|PATCH",
        "goal run instantiationStrategy=singleton|goal run instantiationStrategy=keep-alive|PATCH",
        "goal run instantiationStrategy=singleton|goal run|PATCH",
        // Plugin.
        "plugin demo requiredJavaVersion=17|plugin demo requiredJavaVersion=21|MAJOR",
        "plugin demo requiredJavaVersion=17|plugin demo requiredJavaVersion=11|MINOR",
        "plugin demo requiredJavaVersion=1.8|plugin demo requiredJavaVersion=8|PATCH",
        "plugin demo|plugin demo requiredJavaVersion=17|MAJOR",
        "plugin demo requiredMavenVersion=3.6.3|plugin demo|MINOR",
        "plugin demo requiredMavenVersion=3.6.3|plugin demo requiredMavenVersion=3.9.0|MAJOR",
        "plugin demo requiredMavenVersion=3.9.0|plugin demo requiredMavenVersion=3.6.3|MINOR",
        "plugin demo goalPrefix=demo|plugin demo goalPrefix=dm|MAJOR",
        "plugin demo|plugin renamed|MAJOR",
        // Enum constants.
        "param run.mode type=a.Mode values=A,B|param run.mode type=a.Mode values=A|MAJOR",
        "param run.mode type=a.Mode values=A|param run.mode type=a.Mode values=A,B|MINOR",
        "param run.mode type=a.Mode values=A,B|param run.mode type=a.Mode values=B,C|MAJOR",
        "param run.mode type=a.Mode values=\"\"|param run.mode type=a.Mode values=A|MINOR",
        "param run.mode type=a.Mode|param run.mode type=a.Mode values=A|MINOR",
        "param run.mode type=a.Mode values=A|param run.mode type=a.Mode|MAJOR",
        // Properties of parameter types.
        "property run.patterns.risk type=int|property run.patterns.risk type=java.lang.Integer|PATCH",
        "property run.patterns.risk type=int|property run.patterns.risk type=java.lang.String|MAJOR",
        "property run.patterns.overrides type=java.util.List|property run.patterns.overrides type=java.util.Set|PATCH",
        "property run.patterns.overrides type=java.util.List|property run.patterns.overrides type=a.Patterns|MAJOR",
        "property run.patterns.strategy type=a.Mode values=A,B|property run.patterns.strategy type=a.Mode values=A"
            + "|MAJOR",
        "property run.patterns.strategy type=a.Mode values=A|property run.patterns.strategy type=a.Mode values=A,B"
            + "|MINOR",
        "property run.patterns.strategy type=a.Mode|property run.patterns.strategy type=a.Mode values=A|MINOR",
        "property run.patterns.risk type=int|property run.patterns.risk type=int unknown=x|MAJOR" })
    void attributeRules(String before, String after, Level expected) {
        assertThat(level(before, after)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', value = {
        "goal run|goal run requiresOnline=false inheritedByDefault=true requiresDirectInvocation=false "
            + "instantiationStrategy=per-lookup",
        "goal run requiresOnline=false inheritedByDefault=true requiresDirectInvocation=false "
            + "instantiationStrategy=per-lookup|goal run" })
    void missingGoalAttributeIsMavenDefault(String before, String after) {
        assertThat(compare(before, after)).isEmpty();
    }

    @Test
    void describesScopeChanges() {
        List<Change> changes = compare("goal run requiresDependencyResolution=compile\n",
            "goal run requiresDependencyResolution=test requiresOnline=true\n");

        assertThat(changes).extracting(Change::describe).containsExactly(
            "goal run: requiresDependencyResolution changed from compile to test",
            "goal run: requiresOnline=true added");
        assertThat(changes).extracting(Change::reason).containsExactly(
            "the goal resolves more dependencies; builds get slower or fail offline", "offline builds fail");
    }

    @Test
    void addedGoalAndOptionalParameterAreMinor() {
        String after = BASE + """
                              goal other phase=verify
                              param other.flag type=boolean required=false
                              param run.out type=java.io.File required=true default=${project.build.directory}
                              """;

        List<Change> changes = compare(BASE, after);

        assertThat(changes).extracting(Change::level).containsOnly(Level.MINOR);
        assertThat(changes).extracting(Change::describe).containsExactly(
            "goal other: added", "param other.flag: added", "param run.out: added");
    }

    @Test
    void addedRequiredParameterWithoutDefaultIsMajor() {
        String after = BASE + "param run.token type=java.lang.String required=true property=demo.token\n";

        assertThat(level(BASE, after)).isEqualTo(Level.MAJOR);
    }

    @Test
    void removedParameterIsMajor() {
        String after = BASE.lines().limit(2).map(l -> l + "\n").reduce("", String::concat);

        List<Change> changes = compare(BASE, after);

        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change.level()).isEqualTo(Level.MAJOR);
            assertThat(change.key()).isNull();
            assertThat(change.oldValue()).startsWith("param run.skip ");
            assertThat(change.describe()).isEqualTo("param run.skip: removed");
        });
    }

    @Test
    void describesAttributeChanges() {
        List<Change> changes = compare("param a.b x=1 y=2\n", "param a.b y=3 z=4\n");

        assertThat(changes).extracting(Change::describe).containsExactly("param a.b: x=1 removed",
            "param a.b: y changed from 2 to 3", "param a.b: z=4 added");
    }

    @Test
    void ignoredChangesAreReportedButDoNotCount() {
        String after = BASE.replace("default=false", "default=true");

        List<Change> changes = compare(BASE, after, new Ignore("run.skip", "default", " On purpose (#1). "));

        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change.ignored()).isTrue();
            assertThat(change.justification()).isEqualTo("On purpose (#1).");
            assertThat(change.level()).isEqualTo(Level.MAJOR);
            assertThat(change.effectiveLevel()).isEqualTo(Level.NONE);
        });
        assertThat(ContractComparator.level(changes)).isEqualTo(Level.NONE);
    }

    @Test
    void ignoreOfAnotherKeyDoesNotMatch() {
        String after = BASE.replace("default=false", "default=true");

        List<Change> changes = compare(BASE, after, new Ignore("run.skip", "type", "Not this one."));

        assertThat(ContractComparator.level(changes)).isEqualTo(Level.MAJOR);
    }

    @Test
    void enumConstantRemovedIsMajorAndAddedMinor() {
        List<Change> changes = compare(
            "param scan.scoringStrategy type=a.ScoringStrategy values=AVERAGE,GATEKEEPER,GEOMETRIC\n",
            "param scan.scoringStrategy type=a.ScoringStrategy values=AVERAGE,GEOMETRIC,ROOT_MEAN_SQUARE\n");

        assertThat(changes).extracting(Change::describe).containsExactly(
            "param scan.scoringStrategy: values=GATEKEEPER removed",
            "param scan.scoringStrategy: values=ROOT_MEAN_SQUARE added");
        assertThat(changes).extracting(Change::level).containsExactly(Level.MAJOR, Level.MINOR);
        assertThat(changes).extracting(Change::reason).containsExactly("configurations that use the constant fail",
            "new constant");
    }

    @Test
    void enumConstantsInAnotherOrderAreNoChange() {
        assertThat(compare("param run.mode values=A,B\n", "param run.mode values=B,A\n")).isEmpty();
    }

    @Test
    void ignoredEnumConstantChangesDoNotCount() {
        List<Change> changes = compare("param run.mode values=A,B\n", "param run.mode values=A\n",
            new Ignore("run.mode", "values", "B never worked (#3)."));

        assertThat(changes).singleElement().satisfies(change -> assertThat(change.ignored()).isTrue());
    }

    /**
     * A baseline without the {@code values} key, e.g. read from {@code plugin.xml} or embedded before enum constants
     * were, compares no constants: they are not comparable.
     */
    @Test
    void baselineWithoutValuesComparesNoConstants() {
        Contract baseline = ContractFormat.parse(BASE + "param run.mode type=a.Mode required=false\n");
        Contract current = ContractFormat.parse(ClassReader.SCHEMA.format() + BASE
            + "param run.mode type=a.Mode required=false values=A,B\n");

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("param key values");
    }

    @Test
    void propertyAddedIsMinor() {
        List<Change> changes = compare(BASE, BASE + "property run.skip.reason type=java.lang.String\n");

        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change.describe()).isEqualTo("property run.skip.reason: added");
            assertThat(change.level()).isEqualTo(Level.MINOR);
            assertThat(change.reason()).isEqualTo("new property");
        });
    }

    @Test
    void propertyRemovedIsMajor() {
        List<Change> changes = compare(BASE + "property run.skip.reason type=java.lang.String\n", BASE);

        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change.describe()).isEqualTo("property run.skip.reason: removed");
            assertThat(change.level()).isEqualTo(Level.MAJOR);
        });
    }

    /** A renamed property is a removed one (major) and an added one (minor), as for a parameter. */
    @Test
    void propertyRenamedIsMajor() {
        String before = BASE + "property run.patterns.overrides.multiLine type=boolean\n";
        String after = BASE + "property run.patterns.overrides.multiline type=boolean\n";

        assertThat(compare(before, after)).extracting(Change::describe).containsExactly(
            "property run.patterns.overrides.multiLine: removed", "property run.patterns.overrides.multiline: added");
        assertThat(level(before, after)).isEqualTo(Level.MAJOR);
    }

    @Test
    void propertyEnumConstantsCompareOneByOne() {
        List<Change> changes = compare("property run.patterns.strategy type=a.Mode values=A,B\n",
            "property run.patterns.strategy type=a.Mode values=B,C\n");

        assertThat(changes).extracting(Change::describe).containsExactly(
            "property run.patterns.strategy: values=A removed", "property run.patterns.strategy: values=C added");
    }

    @Test
    void ignoredPropertyChangesDoNotCount() {
        List<Change> changes = compare(BASE + "property run.skip.reason type=java.lang.String\n", BASE,
            new Ignore("run.skip.*", null, "Never documented (#8)."));

        assertThat(changes).singleElement().satisfies(change -> assertThat(change.ignored()).isTrue());
        assertThat(ContractComparator.level(changes)).isEqualTo(Level.NONE);
    }

    @Test
    void propertyDefaultChangedIsMajor() {
        List<Change> changes = compare(BASE + "property run.scoring.errorThreshold type=int default=80\n",
            BASE + "property run.scoring.errorThreshold type=int default=70\n");

        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change.describe()).isEqualTo(
                "property run.scoring.errorThreshold: default changed from 80 to 70");
            assertThat(change.level()).isEqualTo(Level.MAJOR);
            assertThat(change.reason()).isEqualTo("builds that rely on the default behave differently");
        });
    }

    @Test
    void propertyDefaultAddedIsMajor() {
        assertThat(level(BASE + "property run.scoring.label type=java.lang.String\n",
            BASE + "property run.scoring.label type=java.lang.String default=scoring\n")).isEqualTo(Level.MAJOR);
    }

    @Test
    void propertyDefaultRemovedIsMajor() {
        assertThat(level(BASE + "property run.markers type=java.util.List default=test,mock\n",
            BASE + "property run.markers type=java.util.List\n")).isEqualTo(Level.MAJOR);
    }

    /** An empty collection or text ({@code default=""}) is a default of its own, not the absence of one. */
    @Test
    void propertyDefaultEmptyAndNoneDiffer() {
        assertThat(level(BASE + "property run.markers type=java.util.List default=\"\"\n",
            BASE + "property run.markers type=java.util.List\n")).isEqualTo(Level.MAJOR);
    }

    @Test
    void propertyAddedWithADefaultIsMinor() {
        assertThat(level(BASE, BASE + "property run.scoring.label type=java.lang.String default=scoring\n"))
            .isEqualTo(Level.MINOR);
    }

    /**
     * A baseline embedded before property defaults were, e.g. by the release with #8, compares the property lines
     * but not their defaults.
     */
    @Test
    void baselineWithoutPropertyDefaultsComparesNoDefaults() {
        Schema older = Schema.DESCRIPTOR.with(Kind.PARAM, ClassReader.VALUES).with(Kind.PROPERTY, ClassReader.TYPE)
            .with(Kind.PROPERTY, ClassReader.VALUES);
        Contract baseline = ContractFormat.parse(older.format() + BASE
            + "property run.scoring.errorThreshold type=int\n");
        Contract current = ContractFormat.parse(ClassReader.SCHEMA.format() + BASE
            + "property run.scoring.errorThreshold type=int default=80\n");

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("property key default");
    }

    /**
     * A baseline without property lines in its schema, e.g. read from {@code plugin.xml}, written by {@code dump} or
     * embedded before properties were, compares no properties: they are not comparable.
     */
    @Test
    void baselineWithoutPropertyLinesComparesNoProperties() {
        Contract baseline = ContractFormat.parse(Schema.DESCRIPTOR.with(Kind.PARAM, ClassReader.VALUES).format()
            + BASE);
        Contract current = ContractFormat.parse(ClassReader.SCHEMA.format() + BASE
            + "property run.skip.reason type=java.lang.String\n");

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("property lines");
    }

    @Test
    void embeddedContractsCompareTheirProperties() {
        Contract baseline = ContractFormat.parse(ClassReader.SCHEMA.format() + BASE
            + "property run.skip.reason type=java.lang.String\n");
        Contract current = ContractFormat.parse(ClassReader.SCHEMA.format() + BASE);

        assertThat(ContractComparator.compare(baseline, current, List.of())).extracting(Change::describe)
            .containsExactly("property run.skip.reason: removed");
        assertThat(ContractComparator.notComparable(baseline, current)).isEmpty();
    }

    /** The schema of a baseline embedded by an older pinkypromise, without {@code param} {@code default}. */
    private static final String OLDER_SCHEMA = """
                                               # keys plugin: goalPrefix requiredJavaVersion requiredMavenVersion
                                               # keys goal: phase requiresProject aggregator threadSafe
                                               # keys param: type required property
                                               """;

    @Test
    void keysTheBaselineCannotHaveAreNotCompared() {
        String after = BASE.replace("default=false", "default=true").replace("threadSafe=true",
            "threadSafe=true deprecated=true");
        Contract baseline = ContractFormat.parse(OLDER_SCHEMA + BASE.replace(" default=false", ""));
        Contract current = ContractFormat.parse(after);

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current))
            .containsExactly("goal key deprecated", "param key default");
    }

    @Test
    void keysOnlyANewerBaselineHasAreNotCompared() {
        Contract baseline = ContractFormat.parse(OLDER_SCHEMA.replace("property", "property default") + BASE);
        Contract current = ContractFormat.parse(OLDER_SCHEMA + BASE.replace(" default=false", ""));

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("param key default");
    }

    @Test
    void linesOfAKindTheBaselineCannotHaveAreNotCompared() {
        Contract baseline = ContractFormat.parse(
            """
            # keys plugin: goalPrefix requiredJavaVersion requiredMavenVersion
            # keys goal: phase requiresProject aggregator threadSafe deprecated
            plugin demo goalPrefix=demo requiredJavaVersion=17 requiredMavenVersion=3.6.3
            goal run phase=verify requiresProject=true aggregator=false threadSafe=true
            """);
        Contract current = ContractFormat.parse(BASE);

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("param lines");
    }

    @Test
    void sameSchemasCompareEverything() {
        Contract baseline = ContractFormat.parse(Schema.DESCRIPTOR.format() + BASE);
        Contract current = ContractFormat.parse(BASE.replace("default=false", "default=true"));

        assertThat(ContractComparator.compare(baseline, current, List.of())).extracting(Change::describe)
            .containsExactly("param run.skip: default changed from false to true");
        assertThat(ContractComparator.notComparable(baseline, current)).isEmpty();
    }

    /** The kind of the extra section {@code pattern}. */
    private static final Kind PATTERN = Kind.section("pattern");

    /** {@link #BASE} with the extra section {@code pattern}, whose lines are given in the contract file format. */
    private static Contract withPatterns(String lines) {
        return Sections.with(ContractFormat.parse(BASE), Map.of(PATTERN, ContractFormat.parseSection(PATTERN, lines)));
    }

    private static final String PATTERNS = """
                                           pattern "AWS Access Key" risk=90 confidence=95
                                           pattern JWT risk=80
                                           """;

    @Test
    void sectionLineAddedIsMinor() {
        List<Change> changes = ContractComparator.compare(withPatterns(PATTERNS),
            withPatterns(PATTERNS + "pattern \"Groq API Key\" risk=90\n"), List.of());

        assertThat(changes).extracting(Change::describe, Change::level, Change::reason)
            .containsExactly(tuple("pattern Groq API Key: added", Level.MINOR,
                "new pattern"));
        assertThat(changes.get(0).newValue()).isEqualTo("pattern \"Groq API Key\" risk=90");
    }

    @Test
    void sectionLineRemovedIsMajor() {
        List<Change> changes = ContractComparator.compare(withPatterns(PATTERNS),
            withPatterns("pattern JWT risk=80\n"), List.of());

        assertThat(changes).extracting(Change::describe, Change::level, Change::reason)
            .containsExactly(tuple("pattern AWS Access Key: removed", Level.MAJOR,
                "removed; users that rely on it break"));
        assertThat(changes.get(0).oldValue()).isEqualTo("pattern \"AWS Access Key\" risk=90 confidence=95");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "pattern JWT risk=80|pattern JWT risk=70|pattern JWT: risk changed from 80 to 70",
        "pattern JWT risk=80|pattern JWT risk=80 confidence=50|pattern JWT: confidence=50 added",
        "pattern JWT risk=80|pattern JWT|pattern JWT: risk=80 removed" })
    void sectionLineChangedIsMajor(String before, String after, String description) {
        List<Change> changes = ContractComparator.compare(withPatterns(before), withPatterns(after), List.of());

        assertThat(changes).extracting(Change::describe).containsExactly(description);
        assertThat(changes.get(0).level()).isEqualTo(Level.MAJOR);
        assertThat(changes.get(0).reason()).isEqualTo("changed; users that rely on it break");
    }

    /** A renamed line is a removed and an added line: the name identifies it. */
    @Test
    void sectionLineRenamedIsRemovedAndAdded() {
        List<Change> changes = ContractComparator.compare(withPatterns("pattern JWT risk=80\n"),
            withPatterns("pattern \"JSON Web Token\" risk=80\n"), List.of());

        assertThat(changes).extracting(Change::describe)
            .containsExactly("pattern JWT: removed", "pattern JSON Web Token: added");
        assertThat(ContractComparator.level(changes)).isEqualTo(Level.MAJOR);
    }

    @Test
    void sectionLineNamedLikeAGoalIsNotTheGoal() {
        Contract baseline = withPatterns("pattern run\n");

        assertThat(ContractComparator.compare(baseline, withPatterns("pattern run\n"), List.of())).isEmpty();
        assertThat(baseline.byId()).containsKeys("goal run", "pattern/run");
    }

    @Test
    void ignoreAcceptsASectionChange() {
        List<Change> changes = ContractComparator.compare(withPatterns(PATTERNS), withPatterns(""),
            List.of(new Ignore("pattern AWS *", null, "Replaced by the AWS pattern family (#42).")));

        assertThat(changes).extracting(Change::describe, Change::ignored).containsExactly(
            tuple("pattern AWS Access Key: removed", true),
            tuple("pattern JWT: removed", false));
    }

    /** A baseline without the section, e.g. released before the build wrote it, compares none of its lines. */
    @Test
    void sectionTheBaselineDoesNotHaveIsNotCompared() {
        Contract baseline = ContractFormat.parse(BASE);
        Contract current = withPatterns(PATTERNS);

        assertThat(ContractComparator.compare(baseline, current, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(baseline, current)).containsExactly("section pattern");
        assertThat(ContractComparator.compare(current, baseline, List.of())).isEmpty();
        assertThat(ContractComparator.notComparable(current, baseline)).containsExactly("section pattern");
    }

    @Test
    void emptySectionOnBothSidesCompares() {
        Contract empty = withPatterns("");

        assertThat(ContractComparator.compare(empty, withPatterns("pattern JWT\n"), List.of()))
            .extracting(Change::level).containsExactly(Level.MINOR);
        assertThat(ContractComparator.notComparable(empty, withPatterns("pattern JWT\n"))).isEmpty();
        assertThat(Sections.with(ContractFormat.parse(BASE), Map.of(PATTERN, List.<Entry>of())).entries())
            .hasSize(3);
    }
}
