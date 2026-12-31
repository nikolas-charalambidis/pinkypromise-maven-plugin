/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClassReaderTest {

    /** The test classes, the class path of the plugin being built. */
    private static final Path TEST_CLASSES = testClasses();

    @TempDir
    Path dir;

    private final List<String> warnings = new ArrayList<>();

    private ProjectClasses classes;

    @BeforeEach
    void setUp() throws IOException {
        classes = new ProjectClasses(List.of(TEST_CLASSES));
    }

    @AfterEach
    void tearDown() throws IOException {
        classes.close();
    }

    private static Path testClasses() {
        try {
            return Path.of(ClassReaderTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private String read(String contract) {
        return ContractFormat.format(ClassReader.read(ContractFormat.parse(contract), classes, warnings::add));
    }

    private static String param(String type) {
        return "param scan.scoringStrategy type=" + type + " required=false property=scoring.strategy\n";
    }

    @Test
    void addsTheSortedConstantsWithoutInitializingTheEnum() {
        String contract = "plugin demo goalPrefix=demo\ngoal scan phase=verify\n"
            + param(ScoringStrategy.class.getName());

        Contract read = ClassReader.read(ContractFormat.parse(contract), classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract.replace("property=scoring.strategy\n",
            "property=scoring.strategy values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC\n"));
        assertThat(read.schema()).isEqualTo(ClassReader.SCHEMA);
        assertThat(warnings).isEmpty();
    }

    @Test
    void schemaAddsValuesToTheParameterKeys() {
        assertThat(ClassReader.SCHEMA.keys().get(Kind.PARAM)).containsExactly("alias", "type", "required",
            "property", "expression", "default", "deprecated", "values");
        assertThat(ClassReader.SCHEMA.keys().get(Kind.GOAL)).isEqualTo(Schema.DESCRIPTOR.keys().get(Kind.GOAL));
        assertThat(ClassReader.SCHEMA.keys().get(Kind.PROPERTY)).containsExactly("type", "values", "default");
        assertThat(ClassReader.SCHEMA.format()).endsWith("# keys property: type values default\n");
    }

    @Test
    void readsANestedEnumWrittenWithDotsOrAsBinaryName() {
        assertThat(read(param("dev.nichar.pinkypromise.contract.ClassReaderTest.Mode")))
            .endsWith(" values=LOUD,QUIET\n");
        assertThat(read(param(Mode.class.getName()))).endsWith(" values=LOUD,QUIET\n");
        assertThat(warnings).isEmpty();
    }

    @Test
    void enumWithoutConstantsHasEmptyValues() {
        assertThat(read(param(EmptyEnum.class.getName()))).endsWith(" values=\"\"\n");
    }

    @Test
    void leavesOutJdkTypesPrimitivesArraysGenericsAndOtherClasses() {
        String contract = param("java.util.concurrent.TimeUnit") + param("int").replace("scoringStrategy", "a")
            + param("java.lang.String[]").replace("scoringStrategy", "b")
            + param("java.util.List<java.lang.String>").replace("scoringStrategy", "c")
            + param(PropertyFixtures.class.getName()).replace("scoringStrategy", "d")
            + "param scan.e required=false\n";

        assertThat(read(contract)).isEqualTo(contract);
        assertThat(warnings).isEmpty();
    }

    @Test
    void typeThatCannotBeFoundWarnsOnceAndIsLeftOut() {
        String contract = param("dev.nichar.it.Missing") + param("dev.nichar.it.Missing").replace("scan.", "other.");

        assertThat(read(contract)).isEqualTo(contract);
        assertThat(warnings).containsExactly("Cannot load dev.nichar.it.Missing, the type of scan.scoringStrategy, "
            + "so its enum constants are not in the contract: ClassNotFoundException: dev.nichar.it.Missing");
    }

    @Test
    void typeThatCannotBeLinkedWarnsAndIsLeftOut() throws IOException {
        String file = BrokenEnum.class.getName().replace('.', '/') + ".class";
        Path copy = dir.resolve(file);
        Files.createDirectories(copy.getParent());
        Files.copy(TEST_CLASSES.resolve(file), copy);
        classes.close();
        classes = new ProjectClasses(List.of(dir));

        String contract = param(BrokenEnum.class.getName());

        assertThat(read(contract)).isEqualTo(contract);
        assertThat(warnings).singleElement().asString()
            .startsWith("Cannot load " + BrokenEnum.class.getName() + ", the type of scan.scoringStrategy, so its "
                + "enum constants are not in the contract: NoClassDefFoundError: ");
    }

    @Test
    void loadsOnlyFromTheClassPathAndTheJdk() throws Exception {
        assertThat(classes.defines(classes.load(ScoringStrategy.class.getName()))).isTrue();
        assertThat(classes.load(ScoringStrategy.class.getName())).isNotSameAs(ScoringStrategy.class);
        assertThat(classes.defines(classes.load("java.lang.String"))).isFalse();
        // Neither pinkypromise's own classes (when not on the class path) nor Maven's leak in.
        try (ProjectClasses empty = new ProjectClasses(List.of())) {
            assertThatThrownBy(() -> empty.load(ClassReader.class.getName()))
                .isInstanceOf(ClassNotFoundException.class).hasMessage(ClassReader.class.getName());
            assertThatThrownBy(() -> empty.load("org.apache.maven.plugin.Mojo"))
                .isInstanceOf(ClassNotFoundException.class);
        }
    }

    /** The prefix of the converter fixture types. */
    private static final String CONVERTER = ConverterFixtures.class.getName() + "$";

    /** A contract with the parameter {@code scan.patterns} of the declared type {@code Patterns}. */
    private static final String PATTERNS = "plugin demo goalPrefix=demo\ngoal scan phase=verify\n"
        + "param scan.patterns type=" + CONVERTER + "Patterns required=false\n";

    private String readMapped(String contract, Map<String, String> configurationTypes) {
        return ContractFormat.format(ClassReader.read(ContractFormat.parse(contract), Map.of(), configurationTypes,
            classes, warnings::add));
    }

    @Test
    void declaredTypeWithFinalFieldsOnlyHasNoProperties() {
        assertThat(readMapped(PATTERNS, Map.of())).isEqualTo(PATTERNS);
        assertThat(warnings).isEmpty();
    }

    @Test
    void mappedParameterIsWalkedFromItsConfigurationType() {
        String expected = PATTERNS
            + "property scan.patterns.disabledPatterns type=java.util.Set\n"
            + "property scan.patterns.minLength type=int default=8\n"
            + "property scan.patterns.overrides type=java.util.List\n"
            + "property scan.patterns.overrides.multiLine type=boolean default=false\n"
            + "property scan.patterns.overrides.name type=java.lang.String\n"
            + "property scan.patterns.overrides.regex type=java.lang.String\n"
            + "property scan.patterns.strategy type=dev.nichar.pinkypromise.contract.ScoringStrategy "
            + "values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC\n";

        // The binary name of the nested class and its name with dots read the same type.
        assertThat(readMapped(PATTERNS, Map.of("scan.patterns", CONVERTER + "PatternsConverter$Configuration")))
            .isEqualTo(expected);
        assertThat(readMapped(PATTERNS, Map.of("scan.patterns", (CONVERTER + "PatternsConverter.Configuration")
            .replace('$', '.')))).isEqualTo(expected);
        assertThat(warnings).isEmpty();
    }

    @Test
    void mappedEnumGivesTheParameterItsConstantsAndKeepsTheDeclaredType() {
        String contract = "plugin demo goalPrefix=demo\ngoal scan phase=verify\n" + param("java.lang.String");

        assertThat(readMapped(contract, Map.of("scan.scoringStrategy", ScoringStrategy.class.getName())))
            .isEqualTo(contract.replace("property=scoring.strategy\n",
                "property=scoring.strategy values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC\n"));
    }

    @Test
    void mappedTypeWithoutNoArgConstructorHasNoDefaults() {
        assertThat(readMapped(PATTERNS, Map.of("scan.patterns", CONVERTER + "NoDefaults")))
            .isEqualTo(PATTERNS + "property scan.patterns.threshold type=int\n");
        assertThat(warnings).singleElement().asString().startsWith("Cannot create " + CONVERTER + "NoDefaults");
    }

    @Test
    void mappedEnumWhoseConstantsCannotBeReadWarns() throws IOException {
        Path copy = Files.createDirectories(dir.resolve("classes/dev/nichar/pinkypromise/contract"));
        Path source = TEST_CLASSES.resolve("dev/nichar/pinkypromise/contract");
        Files.copy(source.resolve("BrokenEnum.class"), copy.resolve("BrokenEnum.class"));
        String contract = "plugin demo goalPrefix=demo\ngoal scan phase=verify\n" + param("java.lang.String");

        try (ProjectClasses broken = new ProjectClasses(List.of(dir.resolve("classes")))) {
            Contract read = ClassReader.read(ContractFormat.parse(contract), Map.of(),
                Map.of("scan.scoringStrategy", BrokenEnum.class.getName()), broken, warnings::add);

            assertThat(ContractFormat.format(read)).isEqualTo(contract);
        }
        assertThat(warnings).singleElement().asString().startsWith("Cannot read the constants of "
            + BrokenEnum.class.getName() + ", the configuration type of scan.scoringStrategy");
    }

    @Test
    void mappingOfAnUnknownParameterFails() {
        Map<String, String> unknown = Map.of("scan.pattern", CONVERTER + "PatternsConverter$Configuration");

        assertThatThrownBy(() -> readMapped(PATTERNS, unknown)).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("The <configurationType> of 'scan.pattern' names no editable parameter of this plugin; use "
                + "goal.parameter, e.g. scan.patterns");
        assertThatThrownBy(() -> readMapped("plugin demo goalPrefix=demo\n", unknown))
            .hasMessageEndingWith("e.g. scan.patterns");
    }

    @Test
    void mappingToATypeThatCannotBeLoadedFails() {
        assertThatThrownBy(() -> readMapped(PATTERNS, Map.of("scan.patterns", "com.example.Missing")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageStartingWith("Cannot load com.example.Missing, the <configurationType> of 'scan.patterns': "
                + "ClassNotFoundException");
    }

    @Test
    void mappingToAJdkTypeFails() {
        assertThatThrownBy(() -> readMapped(PATTERNS, Map.of("scan.patterns", "java.util.ArrayList")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("The <configurationType> java.util.ArrayList of 'scan.patterns' is not a class of the plugin "
                + "or its runtime dependencies");
    }

    /** A nested enum parameter type. */
    enum Mode {
        QUIET, LOUD
    }
}
