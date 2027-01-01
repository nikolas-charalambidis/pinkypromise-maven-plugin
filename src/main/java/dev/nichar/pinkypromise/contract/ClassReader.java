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
 * Adds the contract part that needs the plugin's classes to a contract read from {@code plugin.xml}: the constants of
 * enum-typed parameters, as the key {@code values}, sorted and comma-separated:
 *
 * <pre>
 * param scan.scoringStrategy type=dev.nichar.facepalm.engine.ScoringStrategy ... values=AVERAGE,GATEKEEPER,GEOMETRIC
 * </pre>
 *
 * <p>
 * The constants are a fact about the class, exactly what Maven's enum conversion accepts; pinkypromise does not read
 * the properties of parameter types, which would mean guessing how Maven configures them. A plugin that wants its
 * nested configuration in the contract writes it as an extra section ({@link Sections}).
 * </p>
 * <p>
 * Classes are read without being initialized, so no code of the plugin runs. Only types of the class path are read;
 * JDK types, primitives and arrays are left out. A type that cannot be loaded is reported to the warning sink once and
 * left out, never an error: the rest of the contract is still complete.
 * </p>
 */
public final class ClassReader {

    /** The key of the sorted, comma-separated constants of an enum-typed parameter. */
    public static final String VALUES = "values";

    /** The keys of a contract with the part {@link #read} adds: those of a plugin descriptor plus {@link #VALUES}. */
    public static final Schema SCHEMA = Schema.DESCRIPTOR.with(Kind.PARAM, VALUES);

    private ClassReader() {
    }

    /**
     * Adds the constants of enum-typed parameters to a contract.
     *
     * @param contract the contract read from {@code plugin.xml}
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per type that cannot be loaded or read
     * @return the contract with {@link #VALUES} on enum-typed parameters, and the schema {@link #SCHEMA}
     */
    public static Contract read(Contract contract, ProjectClasses classes, Consumer<String> warnings) {
        Map<String, String> constantsByType = new HashMap<>();
        List<Entry> entries = new ArrayList<>(contract.entries().size());
        for (Entry entry : contract.entries()) {
            String type = entry.get("type");
            if (!Kind.PARAM.equals(entry.kind()) || !loadable(type)) {
                entries.add(entry);
                continue;
            }
            // Not computeIfAbsent: a type without constants maps to null, and is still loaded (and warned about) once.
            if (!constantsByType.containsKey(type)) {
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
