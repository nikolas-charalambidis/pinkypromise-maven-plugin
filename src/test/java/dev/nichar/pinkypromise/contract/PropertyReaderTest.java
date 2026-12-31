/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PropertyReaderTest {

    /** The test classes, the class path of the plugin being built. */
    private static final Path TEST_CLASSES = testClasses();

    /** The prefix of the fixture types. */
    private static final String FIXTURES = PropertyFixtures.class.getName() + "$";

    /** The lines of the properties of {@code CustomPattern} below a parameter or property named {@code <name>}. */
    private static final String CUSTOM_PATTERN = """
                                                 property <name>.alternatives type=dev.nichar.pinkypromise.contract.PropertyFixtures$CustomPattern[]
                                                 property <name>.baseDir type=java.io.File
                                                 property <name>.byName type=java.util.Map
                                                 property <name>.description type=java.lang.String
                                                 property <name>.multiLine type=boolean default=false
                                                 property <name>.name type=java.lang.String
                                                 property <name>.regex type=java.lang.String
                                                 property <name>.risk type=java.lang.Integer
                                                 property <name>.strategy type=dev.nichar.pinkypromise.contract.ScoringStrategy values=AVERAGE,GATEKEEPER,WEIGHTED_QUADRATIC
                                                 property <name>.tag type=java.lang.String
                                                 """;

    @TempDir
    Path dir;

    private final List<String> warnings = new ArrayList<>();

    private ProjectClasses classes;

    @BeforeEach
    void setUp() throws IOException {
        // Maven's API is not on the test class path of a plugin, only reachable through the fallback.
        classes = new ProjectClasses(List.of(TEST_CLASSES), PropertyReaderTest.class.getClassLoader());
    }

    @AfterEach
    void tearDown() throws IOException {
        classes.close();
    }

    private static Path testClasses() {
        try {
            return Path.of(PropertyReaderTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String param(String name, String type) {
        return "param scan." + name + " type=" + type + " required=false\n";
    }

    /** Reads the contract of goal {@code scan} of {@code ScanMojo}, without the plugin and goal lines. */
    private String read(String params) {
        String contract = "plugin demo goalPrefix=demo\ngoal scan phase=verify\n" + params;
        Contract read = ClassReader.read(ContractFormat.parse(contract), Map.of("scan", FIXTURES + "ScanMojo"),
            classes, warnings::add);
        assertThat(read.schema()).isEqualTo(ClassReader.SCHEMA);
        return ContractFormat.format(read).replace("plugin demo goalPrefix=demo\ngoal scan phase=verify\n", "");
    }

    /** The parameters of goal {@code scan}: two walked as beans, a scalar and a list of strings. */
    private static final String BEANS_AND_SCALARS = param("customPatterns", "java.util.List") + param("names",
        "java.util.List") + param("patterns", FIXTURES + "PatternConfig") + param("threads", "int");

    /** The types the parameters of {@link #BEANS_AND_SCALARS} that are walked as beans can be mapped to. */
    private static final Map<String, String> MAPPABLE = Map.of("scan.patterns", FIXTURES + "PatternConfig",
        "scan.customPatterns", FIXTURES + "CustomPattern");

    /** Reads the contract of goal {@code scan} of {@code ScanMojo} with a configurator and mapped parameters. */
    private String readWith(String params, Map<String, String> configurators, Set<String> mapped) {
        String contract = "goal scan phase=verify\n" + params;
        Map<String, String> configurationTypes = new HashMap<>();
        mapped.forEach(parameter -> configurationTypes.put(parameter, MAPPABLE.get(parameter)));
        return ContractFormat.format(ClassReader.read(ContractFormat.parse(contract), Map.of("scan", FIXTURES
            + "ScanMojo"), configurationTypes, configurators, classes, warnings::add));
    }

    @Test
    void customConfiguratorWarnsOncePerGoalAboutItsBeanParameters() {
        String read = readWith(BEANS_AND_SCALARS, Map.of("scan", "comma-separated"), Set.of());

        assertThat(read).isEqualTo(readWith(BEANS_AND_SCALARS, Map.of(), Set.of())).doesNotContain("comma");
        assertThat(warnings).singleElement().isEqualTo("Goal scan uses the custom configurator comma-separated, so "
            + "the properties of scan.customPatterns, scan.patterns may not match the POM configuration: map the type "
            + "its converter reads with <configurationTypes>.");
    }

    @Test
    void customConfiguratorLeavesOutMappedParameters() {
        readWith(BEANS_AND_SCALARS, Map.of("scan", "comma-separated"), Set.of("scan.patterns"));

        assertThat(warnings).singleElement().asString().contains("the properties of scan.customPatterns may not");
    }

    @Test
    void noWarningWithoutCustomConfiguratorBeanParametersOrUnmappedOnes() {
        readWith(BEANS_AND_SCALARS, Map.of("scan", ClassReader.DEFAULT_CONFIGURATOR), Set.of());
        readWith(BEANS_AND_SCALARS, Map.of("other", "comma-separated"), Set.of());
        readWith(param("names", "java.util.List") + param("threads", "int") + param("missing", "com.example.Missing"),
            Map.of("scan", "comma-separated"), Set.of());
        readWith(BEANS_AND_SCALARS, Map.of("scan", "comma-separated"), Set.of("scan.customPatterns",
            "scan.patterns"));

        assertThat(warnings).noneMatch(warning -> warning.startsWith("Goal "));
    }

    @Test
    void nestedBeanWithAListOfBeans() {
        String patterns = param("patterns", FIXTURES + "PatternConfig");

        assertThat(read(patterns)).isEqualTo(patterns
            + "property scan.patterns.disabledPatterns type=java.util.Set\n"
            + "property scan.patterns.overrides type=java.util.List\n"
            + CUSTOM_PATTERN.replace("<name>", "scan.patterns.overrides"));
        assertThat(warnings).isEmpty();
    }

    @Test
    void leavesOutStaticFinalTransientAndNonPublicSetters() {
        String read = read(param("patterns", FIXTURES + "PatternConfig") + param("pattern", FIXTURES
            + "CustomPattern"));

        assertThat(read).doesNotContain(".DEFAULT", ".activePatterns", ".revision", ".global", ".hidden");
    }

    @Test
    void inheritedFieldSetterOnlyAndAdderOnlyPropertiesAndNestedEnum() {
        String pattern = param("pattern", FIXTURES + "CustomPattern");

        assertThat(read(pattern)).isEqualTo(pattern + CUSTOM_PATTERN.replace("<name>", "scan.pattern"));
    }

    @Test
    void arrayOfBeansIsWalkedButItsCycleStops() {
        String read = read(param("pattern", FIXTURES + "CustomPattern"));

        assertThat(read).contains("property scan.pattern.alternatives type=").doesNotContain(
            "scan.pattern.alternatives.regex");
    }

    @Test
    void cycleIsNotWalkedAgain() {
        String tree = param("tree", FIXTURES + "Node");

        assertThat(read(tree)).isEqualTo(tree
            + """
              property scan.tree.children type=java.util.List
              property scan.tree.label type=java.lang.String
              property scan.tree.parent type=dev.nichar.pinkypromise.contract.PropertyFixtures$Node
              """);
        assertThat(warnings).isEmpty();
    }

    @Test
    void jdkTypesMapsAndScalarsAreNotWalked() {
        String read = read(param("pattern", FIXTURES + "CustomPattern"));

        assertThat(read).doesNotContain("scan.pattern.baseDir.", "scan.pattern.byName.", "scan.pattern.strategy.");
        String scalars = param("root", "java.io.File") + param("threads", "int") + param("skipDirs", "java.util.Set")
            + param("strategy", ScoringStrategy.class.getName()) + param("names", "java.util.List")
            + param("anything", "java.util.List");
        assertThat(read(scalars)).doesNotContain("property ");
    }

    @Test
    void elementTypeOfAListParameterComesFromTheMojoField() {
        String customPatterns = param("customPatterns", "java.util.List");

        assertThat(read(customPatterns)).isEqualTo(customPatterns
            + CUSTOM_PATTERN.replace("<name>", "scan.customPatterns"));
    }

    @Test
    void arrayParameterIsWalkedFromItsComponentType() {
        String patterns = param("patterns", FIXTURES + "CustomPattern[]");

        assertThat(read(patterns)).isEqualTo(patterns + CUSTOM_PATTERN.replace("<name>", "scan.patterns"));
    }

    @Test
    void listParameterWithoutAMojoIsNotWalked() {
        String contract = "goal scan phase=verify\n" + param("customPatterns", "java.util.List");

        Contract read = ClassReader.read(ContractFormat.parse(contract), classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract);
        assertThat(warnings).isEmpty();
    }

    @Test
    void mojoThatCannotBeLoadedWarnsOnce() {
        String contract = "goal scan phase=verify\n" + param("a", "java.util.List") + param("b", "java.util.List");

        Contract read = ClassReader.read(ContractFormat.parse(contract), Map.of("scan", "com.example.Missing"),
            classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract);
        assertThat(warnings).singleElement().asString()
            .startsWith("Cannot load com.example.Missing, the Mojo of scan, so the element types of its collection "
                + "parameters are not walked: ");
    }

    @Test
    void typeThatCannotBeLoadedHasNoProperties() {
        String contract = "goal scan phase=verify\n" + param("x", "com.example.Missing[]");

        Contract read = ClassReader.read(ContractFormat.parse(contract), classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract);
        assertThat(warnings).isEmpty();
    }

    @Test
    void beanThatCannotBeReadWarnsOnceAndHasNoProperties() throws IOException {
        useOnly(FIXTURES + "Unreadable");
        String contract = "goal scan phase=verify\n" + param("a", FIXTURES + "Unreadable")
            + param("b", FIXTURES + "Unreadable");

        Contract read = ClassReader.read(ContractFormat.parse(contract), classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract);
        assertThat(warnings).singleElement().asString().startsWith("Cannot read the properties of " + FIXTURES
            + "Unreadable, so they are not in the contract: java.lang.NoClassDefFoundError: ");
    }

    @Test
    void enumWhoseConstantsCannotBeReadWarnsAndHasNoValues() throws IOException {
        useOnly(FIXTURES + "Broken", BrokenEnum.class.getName());
        String contract = "goal scan phase=verify\n" + param("broken", FIXTURES + "Broken");

        Contract read = ClassReader.read(ContractFormat.parse(contract), classes, warnings::add);

        assertThat(ContractFormat.format(read)).isEqualTo(contract + "property scan.broken.mode type="
            + BrokenEnum.class.getName() + "\n");
        assertThat(warnings).singleElement().asString().startsWith("Cannot read the constants of "
            + BrokenEnum.class.getName() + ", the type of scan.broken.mode, so they are not in the contract: ");
    }

    /** Replaces the class path with a directory of only some of the test classes, so the others are missing. */
    private void useOnly(String... classNames) throws IOException {
        for (String name : classNames) {
            String file = name.replace('.', '/') + ".class";
            Path copy = dir.resolve(file);
            Files.createDirectories(copy.getParent());
            Files.copy(TEST_CLASSES.resolve(file), copy);
        }
        classes.close();
        classes = new ProjectClasses(List.of(dir));
    }

    @Test
    void walkStopsAtTheDepthLimitWithOneWarning() {
        PropertyReader reader = new PropertyReader(classes, Map.of(), warnings::add, 2);
        Entry param = new Entry(Kind.PARAM, "scan.first", Map.of("type", FIXTURES + "First"));

        assertThat(reader.read(param)).extracting(ContractFormat::format).containsExactly(
            "property scan.first.second type=dev.nichar.pinkypromise.contract.PropertyFixtures$Second",
            "property scan.first.second.third type=dev.nichar.pinkypromise.contract.PropertyFixtures$Third");
        assertThat(reader.read(param)).hasSize(2);
        assertThat(warnings).containsExactly("The properties of scan.first.second.third are not in the contract: the "
            + "walk stops 2 levels below the parameter scan.first.");
    }

    @Test
    void defaultDepthLimitIsEightLevels() {
        PropertyReader reader = new PropertyReader(classes, Map.of(), warnings::add);
        Entry param = new Entry(Kind.PARAM, "scan.first", Map.of("type", FIXTURES + "First"));

        assertThat(PropertyReader.MAX_DEPTH).isEqualTo(8);
        assertThat(reader.read(param)).hasSize(3);
        assertThat(warnings).isEmpty();
    }

    @Test
    void setterWinsOverTheFieldAndOverloadsResolveByTypeName() {
        String sizes = param("sizes", FIXTURES + "Overloads");

        assertThat(read(sizes)).isEqualTo(sizes + "property scan.sizes.size type=java.lang.Long\n");
    }

    @Test
    void wildcardsAndTypeVariablesStandForTheirBound() throws NoSuchFieldException {
        Type wildcard = PropertyFixtures.ScanMojo.class.getDeclaredField("anything").getGenericType();

        assertThat(PropertyReader.raw(wildcard)).isEqualTo(List.class);
        assertThat(PropertyReader.raw(((java.lang.reflect.ParameterizedType) wildcard).getActualTypeArguments()[0]))
            .isEqualTo(Object.class);
        assertThat(PropertyReader.raw(Generic.class.getTypeParameters()[0])).isEqualTo(Number.class);
        assertThat(PropertyReader.raw(Generic.class.getDeclaredFields()[0].getGenericType()))
            .isEqualTo(Number[].class);
    }

    /** A generic type, for the bounds of type variables. */
    @SuppressWarnings("unused")
    private static final class Generic<T extends Number> {

        private T[] values;
    }
}
