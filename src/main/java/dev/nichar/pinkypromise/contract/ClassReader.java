/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Reading the defaults creates the beans, which runs their static initializers and constructors; everything else is
 * read without initializing a class. Only types of the class path are read; JDK types, primitives and arrays are left
 * out. A type that cannot be loaded
 * is reported to the warning sink once and left out, never an error: the rest of the contract is still complete.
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
        PropertyReader properties = new PropertyReader(classes, implementations, warnings);
        Map<String, String> constantsByType = new HashMap<>();
        List<Entry> entries = new ArrayList<>(contract.entries().size());
        for (Entry entry : contract.entries()) {
            String type = entry.get("type");
            if (!Kind.PARAM.equals(entry.kind())) {
                entries.add(entry);
                continue;
            }
            // Not computeIfAbsent: a type without constants maps to null, and is still loaded (and warned about) once.
            if (loadable(type) && !constantsByType.containsKey(type)) {
                constantsByType.put(type, constants(type, entry.name(), classes, warnings));
            }
            String constants = constantsByType.get(type);
            if (constants == null) {
                entries.add(entry);
            } else {
                Map<String, String> attributes = new LinkedHashMap<>(entry.attributes());
                attributes.put(VALUES, constants);
                entries.add(new Entry(entry.kind(), entry.name(), attributes));
            }
            entries.addAll(properties.read(entry));
        }
        return new Contract(entries, SCHEMA);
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
