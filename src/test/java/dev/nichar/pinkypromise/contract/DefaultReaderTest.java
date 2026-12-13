/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DefaultReaderTest {

    /** The prefix of the fixture types. */
    private static final String FIXTURES = DefaultFixtures.class.getName() + "$";

    private final List<String> warnings = new ArrayList<>();

    private ProjectClasses classes;

    @BeforeEach
    void setUp() throws IOException, URISyntaxException {
        Path testClasses = Path.of(DefaultReaderTest.class.getProtectionDomain().getCodeSource().getLocation()
            .toURI());
        classes = new ProjectClasses(List.of(testClasses));
    }

    @AfterEach
    void tearDown() throws IOException {
        classes.close();
    }

    /** Reads the property lines of a parameter of a fixture type, without the parameter line. */
    private List<String> read(String type) {
        String param = "param scan.config type=" + FIXTURES + type + " required=false";
        Contract read = ClassReader.read(ContractFormat.parse(param + "\n"), classes, warnings::add);
        return read.entries().stream().skip(1).map(ContractFormat::format)
            .map(line -> line.replace(FIXTURES, "")).toList();
    }

    @Test
    void scalarsAndEnumsAreWrittenAsInAPom() {
        assertThat(read("Scoring")).containsExactly(
            "property scan.config.cacheDir type=java.nio.file.Path default=target/cache",
            "property scan.config.empty type=java.lang.String default=\"\"",
            "property scan.config.errorThreshold type=int default=80",
            "property scan.config.failOnError type=boolean default=true",
            "property scan.config.label type=java.lang.String default=scoring",
            "property scan.config.maxFileSizeBytes type=long default=5242880",
            "property scan.config.none type=java.lang.String",
            "property scan.config.ratio type=java.math.BigDecimal default=1.25",
            "property scan.config.reportDir type=java.io.File default=target/facepalm",
            "property scan.config.separator type=char default=;",
            "property scan.config.strategy type=Strategy "
                + "values=AVERAGE,WEIGHTED_QUADRATIC default=WEIGHTED_QUADRATIC",
            "property scan.config.warningThreshold type=java.lang.Integer default=40",
            "property scan.config.weight type=double default=0.5");
        assertThat(warnings).isEmpty();
    }

    @Test
    void collectionsAndArraysOfScalarsAreCommaSeparatedAndSetsSorted() {
        assertThat(read("Evaluator")).containsExactly(
            "property scan.config.byName type=java.util.Map",
            "property scan.config.emptyMarkers type=java.util.List default=\"\"",
            "property scan.config.highRiskExtensions type=java.util.Set default=.env,.properties,.yml",
            "property scan.config.keywords type=java.lang.String[] default=dummy,fake",
            "property scan.config.multiLine type=java.lang.String",
            "property scan.config.noMarkers type=java.util.List",
            "property scan.config.other type=java.lang.Object",
            "property scan.config.strategies type=java.util.List default=WEIGHTED_QUADRATIC,AVERAGE",
            "property scan.config.testPathMarkers type=java.util.List default=test,mock,spec",
            "property scan.config.weights type=int[] default=3,1,2",
            "property scan.config.withBean type=java.util.List",
            "property scan.config.withNull type=java.util.List");
        assertThat(warnings).isEmpty();
    }

    @Test
    void setterOnlyPropertiesHaveTheValueOfTheirGetter() {
        assertThat(read("SetterOnly")).containsExactly(
            "property scan.config.broken type=java.lang.String",
            "property scan.config.enabled type=boolean default=true",
            "property scan.config.level type=java.lang.String default=high",
            "property scan.config.unreadable type=java.lang.String");
        assertThat(warnings).containsExactly("Cannot read the default of broken in " + FIXTURES + "SetterOnly, so it "
            + "is not in the contract: java.lang.IllegalStateException: not yet");
    }

    @Test
    void privateConstructorIsCalled() {
        assertThat(read("Private")).containsExactly("property scan.config.mode type=java.lang.String default=strict");
    }

    @Test
    void constructorRunsWithTheProjectClassLoaderAsContextClassLoader() {
        ClassLoader before = Thread.currentThread().getContextClassLoader();

        assertThat(read("ContextLoader")).containsExactly(
            "property scan.config.loader type=java.lang.String default=pinkypromise-project");
        assertThat(Thread.currentThread().getContextClassLoader()).isSameAs(before);
    }

    @Test
    void beanWithoutANoArgConstructorIsSkippedWithAWarning() {
        assertThat(read("NoDefaultConstructor")).containsExactly("property scan.config.name type=java.lang.String");
        assertThat(warnings).containsExactly("Cannot create " + FIXTURES + "NoDefaultConstructor with its no-arg "
            + "constructor, so the defaults of its properties are not in the contract: "
            + "java.lang.NoSuchMethodException: it has no no-arg constructor");
    }

    @Test
    void beanWhoseConstructorThrowsIsSkippedWithAWarning() {
        assertThat(read("ThrowingConstructor")).containsExactly("property scan.config.name type=java.lang.String");
        assertThat(warnings).containsExactly("Cannot create " + FIXTURES + "ThrowingConstructor with its no-arg "
            + "constructor, so the defaults of its properties are not in the contract: "
            + "java.lang.IllegalStateException: no configuration");
    }

    @Test
    void beanWhoseStaticInitializerFailsIsSkippedWithAWarning() {
        assertThat(read("FailingInitializer")).containsExactly("property scan.config.name type=java.lang.String");
        assertThat(warnings).containsExactly("Cannot create " + FIXTURES
            + "FailingInitializer with its no-arg constructor, so the defaults of its properties are not in the "
            + "contract: java.lang.IllegalStateException: no environment");
    }

    @Test
    void nestedBeansThatCannotBeCreatedAreSkippedOnceEach() {
        String params = "param scan.a type=" + FIXTURES + "Holder required=false\nparam scan.b type=" + FIXTURES
            + "Holder required=false\n";
        Contract read = ClassReader.read(ContractFormat.parse(params), classes, warnings::add);

        assertThat(ContractFormat.format(read).replace(FIXTURES, "")).contains(
            "property scan.a.count type=int default=2\n"
                + "property scan.a.first type=Abstract\n"
                + "property scan.a.first.name type=java.lang.String\n",
            "property scan.b.second.name type=java.lang.String\n");
        assertThat(warnings).containsExactly(
            "Cannot create " + FIXTURES + "Abstract with its no-arg constructor, so the defaults of its properties "
                + "are not in the contract: java.lang.InstantiationException: it is abstract",
            "Cannot create " + FIXTURES + "NoDefaultConstructor with its no-arg constructor, so the defaults of its "
                + "properties are not in the contract: java.lang.NoSuchMethodException: it has no no-arg "
                + "constructor");
    }

    @Test
    void nestedBeansHaveTheirOwnDefaultsAtDepth() {
        assertThat(read("Outer")).containsExactly(
            "property scan.config.middle type=Middle",
            "property scan.config.middle.inner type=Inner",
            "property scan.config.middle.inner.leaf type=java.lang.String default=deep",
            "property scan.config.middle.level type=int default=2",
            "property scan.config.name type=java.lang.String default=outer");
        assertThat(warnings).isEmpty();
    }

    @Test
    void interfaceIsSkippedWithAWarning() throws ClassNotFoundException {
        DefaultReader reader = new DefaultReader(classes, warnings::add);

        assertThat(reader.read(classes.load(Runnable.class.getName()), Set.of("x"))).isEmpty();
        assertThat(reader.read(classes.load(FIXTURES + "Private"), Set.of("mode", "missing")))
            .isEqualTo(Map.of("mode", "strict"));
        assertThat(warnings).singleElement().asString().endsWith("java.lang.InstantiationException: it is abstract");
    }

    @Test
    void formatsValuesAsAPomSetsThem() {
        assertThat(DefaultReader.format(null)).isNull();
        assertThat(DefaultReader.format("")).isEmpty();
        assertThat(DefaultReader.format(List.of())).isEmpty();
        assertThat(DefaultReader.format(new String[0])).isEmpty();
        assertThat(DefaultReader.format(new File("a/b"))).isEqualTo("a/b");
        assertThat(DefaultReader.format(Path.of("a", "b"))).isEqualTo("a/b");
        assertThat(DefaultReader.format(Set.of(3, 1, 2))).isEqualTo("1,2,3");
        assertThat(DefaultReader.format("a\rb")).isNull();
        assertThat(DefaultReader.format(new StringBuilder("text"))).isNull();
        assertThat(DefaultReader.format(new Number() {

            private static final long serialVersionUID = 1L;

            @Override
            public int intValue() {
                return 0;
            }

            @Override
            public long longValue() {
                return 0;
            }

            @Override
            public float floatValue() {
                return 0;
            }

            @Override
            public double doubleValue() {
                return 0;
            }
        })).isNull();
    }
}
