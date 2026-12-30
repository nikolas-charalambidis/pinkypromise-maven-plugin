/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Adds the contract parts that need the plugin's classes to a contract read from {@code plugin.xml}: the constants of
 * enum-typed parameters, as the key {@code values}, sorted and comma-separated, and the settable properties of the
 * types of parameters, as {@link Kind#PROPERTY} lines after their parameter ({@link PropertyReader}), with their
 * initial values as {@code default} ({@link DefaultReader}):
 *
 * <pre>
 * param scan.scoringStrategy type=dev.nichar.facepalm.engine.ScoringStrategy ... values=AVERAGE,GATEKEEPER,GEOMETRIC
 * param scan.patterns type=dev.nichar.facepalm.config.PatternConfig required=false
 * property scan.patterns.overrides type=java.util.List
 * param scan.scoring type=dev.nichar.facepalm.config.ScoringConfig required=false
 * property scan.scoring.errorThreshold type=int default=80
 * </pre>
 *
 * <p>
 * A parameter mapped to the type a custom converter reads its configuration into ({@code configurationTypes}) is read
 * from that type instead: its constants, properties and defaults; its parameter line keeps the declared type.
 * </p>
 * <p>
 * Reading the defaults creates the beans, which runs their static initializers and constructors; everything else is
 * read without initializing a class. Only types of the class path are read; JDK types, primitives and arrays are left
 * out. A type that cannot be loaded
 * is reported to the warning sink once and left out, never an error: the rest of the contract is still complete.
 * </p>
 * <p>
 * A goal with a custom configurator ({@code @Mojo(configurator = ...)}) may read its configuration into other types
 * than the parameter types, through its own converters. For each such goal with parameters walked as beans, one warning
 * names them, as their properties may not match the POM; parameters mapped to the type their converter reads are left
 * out.
 * </p>
 */
public final class ClassReader {

    /** The key of the sorted, comma-separated constants of an enum-typed parameter. */
    public static final String VALUES = "values";

    /** The key of the raw type of a property. */
    public static final String TYPE = "type";

    /** The key of the initial value of a property, as {@link DefaultReader} reads it. */
    public static final String DEFAULT = "default";

    /**
     * The keys of a contract with the parts {@link #read} adds: those of a plugin descriptor plus {@link #VALUES} on
     * parameters, and {@link Kind#PROPERTY} lines with {@link #TYPE}, {@link #VALUES} and {@link #DEFAULT}.
     */
    public static final Schema SCHEMA = Schema.DESCRIPTOR.with(Kind.PARAM, VALUES).with(Kind.PROPERTY, TYPE)
        .with(Kind.PROPERTY, VALUES).with(Kind.PROPERTY, DEFAULT);

    /** The role hint of Maven's default configurator, which reads the configuration into the parameter types. */
    public static final String DEFAULT_CONFIGURATOR = "basic";

    private ClassReader() {
    }

    /**
     * Adds the constants of enum-typed parameters and the properties of parameter types to a contract, without the
     * Mojo classes: the element types of collection parameters are unknown, so they are not walked.
     *
     * @param contract the contract read from {@code plugin.xml}
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per type that cannot be loaded or read
     * @return the contract with {@link #VALUES} on enum-typed parameters, {@link Kind#PROPERTY} lines, and the schema
     * {@link #SCHEMA}
     */
    public static Contract read(Contract contract, ProjectClasses classes, Consumer<String> warnings) {
        return read(contract, Map.of(), classes, warnings);
    }

    /**
     * Adds the constants of enum-typed parameters and the properties of parameter types to a contract.
     *
     * @param contract the contract read from {@code plugin.xml}
     * @param implementations the Mojo class name by goal ({@link DescriptorReader#implementations}), to read the
     * element types of collection parameters
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per type that cannot be loaded or read
     * @return the contract with {@link #VALUES} on enum-typed parameters, {@link Kind#PROPERTY} lines after their
     * parameters, and the schema {@link #SCHEMA}
     */
    public static Contract read(Contract contract,
                                Map<String, String> implementations,
                                ProjectClasses classes,
                                Consumer<String> warnings) {
        return read(contract, implementations, Map.of(), classes, warnings);
    }

    /**
     * Adds the constants of enum-typed parameters and the properties of parameter types to a contract, reading mapped
     * parameters from the type their converter reads.
     *
     * @param contract the contract read from {@code plugin.xml}
     * @param implementations the Mojo class name by goal ({@link DescriptorReader#implementations}), to read the
     * element types of collection parameters
     * @param configurationTypes the class name by parameter ({@code goal.parameter}) that a custom converter reads the
     * parameter's configuration into
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per type that cannot be loaded or read
     * @return the contract with {@link #VALUES} on enum-typed parameters, {@link Kind#PROPERTY} lines after their
     * parameters, and the schema {@link #SCHEMA}
     * @throws IllegalArgumentException when a mapped parameter is not an editable parameter of the contract, or its
     * type cannot be loaded or is not a class of the class path
     */
    public static Contract read(Contract contract,
                                Map<String, String> implementations,
                                Map<String, String> configurationTypes,
                                ProjectClasses classes,
                                Consumer<String> warnings) {
        return read(contract, implementations, configurationTypes, Map.of(), classes, warnings);
    }

    /**
     * Adds the constants of enum-typed parameters and the properties of parameter types to a contract, reading mapped
     * parameters from the type their converter reads, and warns once per goal with a custom configurator whose
     * unmapped parameters are walked as beans. For a mapped parameter, the constants (when the type is an enum) and
     * the properties with their defaults come from the mapped type, walked like a declared one; its parameter line
     * keeps its declared {@code type}.
     *
     * @param contract the contract read from {@code plugin.xml}
     * @param implementations the Mojo class name by goal ({@link DescriptorReader#implementations}), to read the
     * element types of collection parameters
     * @param configurationTypes the class name by parameter ({@code goal.parameter}) that a custom converter reads the
     * parameter's configuration into; a nested class as {@code Outer$Inner} or {@code Outer.Inner}
     * @param configurators the configurator role hint by goal ({@link DescriptorReader#configurators})
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per type that cannot be loaded or read, and per goal with a custom
     * configurator
     * @return the contract with {@link #VALUES} on enum-typed parameters, {@link Kind#PROPERTY} lines after their
     * parameters, and the schema {@link #SCHEMA}
     * @throws IllegalArgumentException when a mapped parameter is not an editable parameter of the contract, or its
     * type cannot be loaded or is not a class of the class path
     */
    public static Contract read(Contract contract,
                                Map<String, String> implementations,
                                Map<String, String> configurationTypes,
                                Map<String, String> configurators,
                                ProjectClasses classes,
                                Consumer<String> warnings) {
        Map<String, Class<?>> mapped = mappedTypes(contract, configurationTypes, classes);
        PropertyReader properties = new PropertyReader(classes, implementations, warnings);
        Map<String, String> constantsByType = new HashMap<>();
        Map<String, List<String>> beansByGoal = new LinkedHashMap<>();
        List<Entry> entries = new ArrayList<>(contract.entries().size());
        for (Entry entry : contract.entries()) {
            String type = entry.get("type");
            if (!Kind.PARAM.equals(entry.kind())) {
                entries.add(entry);
                continue;
            }
            Class<?> mappedType = mapped.get(entry.name());
            String constants;
            if (mappedType != null) {
                constants = constants(mappedType, entry.name(), warnings);
            } else {
                // Not computeIfAbsent: a type without constants maps to null, and is still loaded (and warned about)
                // once.
                if (loadable(type) && !constantsByType.containsKey(type)) {
                    constantsByType.put(type, constants(type, entry.name(), classes, warnings));
                }
                constants = constantsByType.get(type);
            }
            if (constants == null) {
                entries.add(entry);
            } else {
                Map<String, String> attributes = new LinkedHashMap<>(entry.attributes());
                attributes.put(VALUES, constants);
                entries.add(new Entry(entry.kind(), entry.name(), attributes));
            }
            entries.addAll(mappedType != null ? properties.read(entry, mappedType) : properties.read(entry));
            String goal = goal(entry.name());
            if (custom(configurators.get(goal)) && mappedType == null && properties.walks(entry)) {
                beansByGoal.computeIfAbsent(goal, g -> new ArrayList<>()).add(entry.name());
            }
        }
        beansByGoal.forEach((goal, beans) -> warnings.accept("Goal " + goal + " uses the custom configurator "
            + configurators.get(goal) + ", so the properties of " + String.join(", ", beans) + " may not match the "
            + "POM configuration: map the type its converter reads with <configurationTypes>."));
        return new Contract(entries, SCHEMA);
    }

    /** Tells whether a configurator role hint is a custom one: set, and not Maven's default. */
    private static boolean custom(String configurator) {
        return configurator != null && !DEFAULT_CONFIGURATOR.equals(configurator);
    }

    /** Returns the goal of a parameter named {@code goal.parameter}. */
    private static String goal(String parameter) {
        int dot = parameter.indexOf('.');
        return dot > 0 ? parameter.substring(0, dot) : parameter;
    }

    /**
     * Loads the mapped types by parameter.
     *
     * @throws IllegalArgumentException when a parameter is not in the contract, or its type cannot be loaded or is not
     * a class of the class path
     */
    private static Map<String, Class<?>> mappedTypes(Contract contract,
                                                     Map<String, String> configurationTypes,
                                                     ProjectClasses classes) {
        Set<String> parameters = new HashSet<>();
        contract.entries().stream().filter(entry -> Kind.PARAM.equals(entry.kind()))
            .forEach(entry -> parameters.add(entry.name()));
        Map<String, Class<?>> mapped = new HashMap<>();
        configurationTypes.forEach((parameter, typeName) -> {
            if (!parameters.contains(parameter)) {
                throw new IllegalArgumentException("The <configurationType> of '" + parameter + "' names no editable "
                    + "parameter of this plugin; use goal.parameter, e.g. " + example(parameters));
            }
            Class<?> type;
            try {
                type = classes.load(typeName);
            } catch (ClassNotFoundException | LinkageError e) {
                throw new IllegalArgumentException("Cannot load " + typeName + ", the <configurationType> of '"
                    + parameter + "': " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            }
            if (!classes.defines(type)) {
                throw new IllegalArgumentException("The <configurationType> " + typeName + " of '" + parameter
                    + "' is not a class of the plugin or its runtime dependencies");
            }
            mapped.put(parameter, type);
        });
        return mapped;
    }

    /** Returns the first parameter name in order, as an example, or a placeholder when the plugin has none. */
    private static String example(Set<String> parameters) {
        return parameters.stream().sorted().findFirst().orElse("scan.patterns");
    }

    /** Returns the constants of a mapped type, or {@code null} when it is not an enum or they cannot be read. */
    private static String constants(Class<?> type, String parameter, Consumer<String> warnings) {
        try {
            return constants(type);
        } catch (LinkageError e) {
            warnings.accept("Cannot read the constants of " + type.getTypeName() + ", the configuration type of "
                + parameter + ", so they are not in the contract: " + e);
            return null;
        }
    }

    /**
     * Returns the constants of an enum declared on the class path, without initializing it: the public fields that
     * are enum constants, rather than {@code getEnumConstants()}, which runs its static initializer.
     *
     * @param type the class
     * @return the sorted constant names, comma-separated (empty for an enum without constants), or {@code null} when
     * the class is not an enum
     * @throws LinkageError when a type of a public field cannot be loaded
     */
    static String constants(Class<?> type) {
        if (!type.isEnum()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (Field field : type.getFields()) {
            if (field.isEnumConstant()) {
                names.add(field.getName());
            }
        }
        names.sort(null);
        return String.join(",", names);
    }

    /** Tells whether a type name may be a class of the class path: not a primitive, an array or generic. */
    private static boolean loadable(String type) {
        return type != null && type.indexOf('.') > 0 && type.indexOf('[') < 0 && type.indexOf('<') < 0;
    }

    /** Returns the constants of a type of the class path, or {@code null} when it is not one or not an enum. */
    private static String constants(String typeName,
                                    String parameter,
                                    ProjectClasses classes,
                                    Consumer<String> warnings) {
        try {
            Class<?> type = classes.load(typeName);
            return classes.defines(type) ? constants(type) : null;
        } catch (ClassNotFoundException | LinkageError e) {
            warnings.accept("Cannot load " + typeName + ", the type of " + parameter + ", so its enum constants are "
                + "not in the contract: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return null;
        }
    }
}
