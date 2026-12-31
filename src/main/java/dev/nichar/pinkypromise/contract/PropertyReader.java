/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Walks the type of a parameter and returns one {@link Kind#PROPERTY} line per property a POM can set in it, the way
 * Maven's configurator (Eclipse Sisu's {@code CompositeBeanHelper}) resolves a child element {@code <name>}:
 *
 * <pre>
 * param scan.patterns type=dev.nichar.facepalm.config.PatternConfig required=false
 * property scan.patterns.disabledPatterns type=java.util.Set
 * property scan.patterns.overrides type=java.util.List
 * property scan.patterns.overrides.name type=java.lang.String
 * param scan.scoring type=dev.nichar.facepalm.config.ScoringConfig required=false
 * property scan.scoring.errorThreshold type=int default=80
 * </pre>
 *
 * <ul>
 * <li>A property is a public {@code set<Name>} or {@code add<Name>} method with one parameter, or a field of any
 * visibility, declared by the type or one of its superclasses. Its type is that of the setter, else the adder, else
 * the field. Static, final, transient and synthetic fields are left out: Maven does not set static fields, and final
 * and transient fields hold state the plugin computes, not configuration.</li>
 * <li>The type of a property is walked when it is a class of the plugin's class path (a bean). The element type of a
 * collection comes from its generic type argument, the component type of an array from the array. A {@code Map} is not
 * walked: its child elements are free keys with text values.</li>
 * <li>JDK types, enums, primitives and Maven's own types are not walked. An enum-typed property gets its constants as
 * {@code values}, like a parameter.</li>
 * <li>A type already being walked (a cycle) is not walked again, and the walk stops {@value #MAX_DEPTH} levels below
 * the parameter, with a warning.</li>
 * <li>The initial value of a property in a bean created with its no-arg constructor is its {@code default}
 * ({@link DefaultReader}), when it has a textual form.</li>
 * </ul>
 * <p>
 * The element type of a collection parameter is not in {@code plugin.xml}: it comes from the generic type of the
 * parameter's field or setter in the Mojo class. Only the beans whose properties are written are created, which
 * initializes them; a type that cannot be read is reported to the warning sink once and left out.
 * </p>
 */
final class PropertyReader {

    /** How many levels below a parameter the walk goes: {@code goal.param.a.b} is two levels. */
    static final int MAX_DEPTH = 8;

    /** The classes of the plugin and its runtime dependencies. */
    private final ProjectClasses classes;

    /** The Mojo class name by goal. */
    private final Map<String, String> implementations;

    /** Receives one message per type that cannot be read. */
    private final Consumer<String> warnings;

    /** How many levels below a parameter the walk goes. */
    private final int maxDepth;

    /** Reads the defaults of the properties of the beans. */
    private final DefaultReader defaults;

    /** The properties of each type read so far, empty for a type that cannot be read. */
    private final Map<Class<?>, SortedMap<String, Type>> propertiesByType = new HashMap<>();

    /** The loaded Mojo class by goal, {@code null} for one that cannot be loaded. */
    private final Map<String, Class<?>> mojos = new HashMap<>();

    /** The types and goals already warned about. */
    private final Set<Object> warned = new HashSet<>();

    /**
     * Creates a reader.
     *
     * @param classes the classes of the plugin and its runtime dependencies
     * @param implementations the Mojo class name by goal, to read the element types of collection parameters
     * @param warnings receives one message per type that cannot be read
     */
    PropertyReader(ProjectClasses classes, Map<String, String> implementations, Consumer<String> warnings) {
        this(classes, implementations, warnings, MAX_DEPTH);
    }

    /**
     * Creates a reader with another depth limit.
     *
     * @param classes the classes of the plugin and its runtime dependencies
     * @param implementations the Mojo class name by goal, to read the element types of collection parameters
     * @param warnings receives one message per type that cannot be read
     * @param maxDepth how many levels below a parameter the walk goes
     */
    PropertyReader(ProjectClasses classes,
                   Map<String, String> implementations,
                   Consumer<String> warnings,
                   int maxDepth) {
        this.classes = classes;
        this.implementations = implementations;
        this.warnings = warnings;
        this.maxDepth = maxDepth;
        this.defaults = new DefaultReader(classes, warnings);
    }

    /**
     * Returns the properties of a parameter's type, depth first, sorted by name on each level.
     *
     * @param param the parameter line, named {@code goal.parameter}
     * @return the property lines, empty when the type is not walked
     */
    List<Entry> read(Entry param) {
        Type type = parameterType(param);
        return type != null ? read(param, type) : new ArrayList<>();
    }

    /**
     * Returns the properties of another type than the parameter's declared one, such as the type a custom converter
     * reads the parameter's configuration into, walked the same way.
     *
     * @param param the parameter line, named {@code goal.parameter}
     * @param type the type to walk
     * @return the property lines, empty when the type is not walked
     */
    List<Entry> read(Entry param, Type type) {
        List<Entry> lines = new ArrayList<>();
        walk(param.name(), param.name(), type, new HashSet<>(), lines);
        return lines;
    }

    /**
     * Tells whether the type of a parameter is walked as a bean: a class of the class path, or a collection or array of
     * one. Its properties are what a POM sets, unless a custom configurator reads the configuration into another type.
     *
     * @param param the parameter line, named {@code goal.parameter}
     * @return {@code true} when {@link #read} walks the type, even if it has no properties
     */
    boolean walks(Entry param) {
        Type type = parameterType(param);
        return type != null && bean(type) != null;
    }

    /**
     * Walks the bean a type holds, if any, and adds a line per property.
     *
     * @param param the parameter, {@code goal.parameter}
     * @param prefix the name of the parameter or property of the type
     * @param type the type
     * @param path the beans being walked, from the parameter down
     * @param lines receives the property lines
     */
    private void walk(String param, String prefix, Type type, Set<Class<?>> path, List<Entry> lines) {
        Class<?> bean = bean(type);
        if (bean == null || path.contains(bean)) {
            return;
        }
        if (path.size() == maxDepth) {
            warnOnce("depth " + param, "The properties of " + prefix + " are not in the contract: the walk stops "
                + maxDepth + " levels below the parameter " + param + ".");
            return;
        }
        path.add(bean);
        SortedMap<String, Type> properties = properties(bean);
        Map<String, String> initial = properties.isEmpty() ? Map.of() : defaults.read(bean, properties.keySet());
        properties.forEach((name, propertyType) -> {
            String line = prefix + "." + name;
            lines.add(entry(line, propertyType, initial.get(name)));
            walk(param, line, propertyType, path, lines);
        });
        path.remove(bean);
    }

    /**
     * Returns the line of a property, with its raw type, for an enum of the class path its constants, and its default
     * when it has one.
     */
    private Entry entry(String name, Type type, String initial) {
        Map<String, String> attributes = new LinkedHashMap<>();
        Class<?> raw = raw(type);
        attributes.put("type", raw.getTypeName());
        if (raw.isEnum() && classes.defines(raw)) {
            try {
                attributes.put(ClassReader.VALUES, ClassReader.constants(raw));
            } catch (LinkageError e) {
                warnOnce(raw, "Cannot read the constants of " + raw.getTypeName() + ", the type of " + name
                    + ", so they are not in the contract: " + e);
            }
        }
        if (initial != null) {
            attributes.put(ClassReader.DEFAULT, initial);
        }
        return new Entry(Kind.PROPERTY, name, attributes);
    }

    /**
     * Returns the class whose properties a type holds: the type itself when it is a class of the class path, the
     * element type of a collection or the component type of an array; {@code null} when there is none.
     */
    private Class<?> bean(Type type) {
        Class<?> raw = raw(type);
        if (raw.isArray()) {
            return bean(type instanceof GenericArrayType array ? array.getGenericComponentType()
                : raw.getComponentType());
        }
        if (Collection.class.isAssignableFrom(raw)) {
            Type element = elementType(type);
            return element != null ? bean(element) : null;
        }
        boolean walked = !Map.class.isAssignableFrom(raw) && !raw.isPrimitive() && !raw.isEnum()
            && !raw.isAnnotation() && classes.defines(raw);
        return walked ? raw : null;
    }

    /** Returns the type argument of a generic collection type, or {@code null} for a raw one. */
    private static Type elementType(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            Type[] arguments = parameterized.getActualTypeArguments();
            return arguments.length == 1 ? arguments[0] : null;
        }
        return null;
    }

    /** Returns the class of a type; a wildcard or type variable stands for its first bound, as Maven reads it. */
    static Class<?> raw(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            return raw(parameterized.getRawType());
        }
        if (type instanceof GenericArrayType array) {
            return raw(array.getGenericComponentType()).arrayType();
        }
        if (type instanceof WildcardType wildcard) {
            return raw(wildcard.getUpperBounds()[0]);
        }
        if (type instanceof TypeVariable<?> variable) {
            return raw(variable.getBounds()[0]);
        }
        return (Class<?>) type;
    }

    /**
     * Returns the type of a parameter: the class {@code plugin.xml} names (the component type of an array), or, for a
     * collection, the generic type of the parameter's field or setter in the Mojo class. {@code null} when the type
     * cannot be loaded; {@link ClassReader} warns about it already.
     */
    private Type parameterType(Entry param) {
        String typeName = param.get("type");
        if (typeName == null) {
            return null;
        }
        while (typeName.endsWith("[]")) {
            typeName = typeName.substring(0, typeName.length() - 2);
        }
        Class<?> type;
        try {
            type = typeName.indexOf('.') > 0 && typeName.indexOf('<') < 0 ? classes.load(typeName) : null;
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
        if (type == null || !Collection.class.isAssignableFrom(type)) {
            return type;
        }
        int dot = param.name().indexOf('.');
        Class<?> mojo = dot > 0 ? mojo(param.name().substring(0, dot)) : null;
        Type declared = mojo != null ? properties(mojo).get(param.name().substring(dot + 1)) : null;
        return declared != null ? declared : type;
    }

    /** Returns the Mojo class of a goal, or {@code null} when it is unknown or cannot be loaded. */
    private Class<?> mojo(String goal) {
        if (!mojos.containsKey(goal)) {
            String name = implementations.get(goal);
            Class<?> mojo = null;
            try {
                mojo = name != null ? classes.load(name) : null;
            } catch (ClassNotFoundException | LinkageError e) {
                warnOnce(goal, "Cannot load " + name + ", the Mojo of " + goal + ", so the element types of its "
                    + "collection parameters are not walked: " + e);
            }
            mojos.put(goal, mojo);
        }
        return mojos.get(goal);
    }

    /** Returns the properties of a class of the class path by name, empty when they cannot be read. */
    private SortedMap<String, Type> properties(Class<?> type) {
        return propertiesByType.computeIfAbsent(type, this::readProperties);
    }

    private SortedMap<String, Type> readProperties(Class<?> type) {
        SortedMap<String, Type> properties = new TreeMap<>();
        try {
            for (Class<?> c = type; c != null && classes.defines(c); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (settable(field)) {
                        // A field of a subclass hides one of the same name in a superclass.
                        properties.putIfAbsent(field.getName(), field.getGenericType());
                    }
                }
            }
            // A setter wins over an adder, and both over a field, as in Maven.
            properties.putAll(methods(type, "add"));
            properties.putAll(methods(type, "set"));
        } catch (RuntimeException | LinkageError e) {
            warnOnce(type, "Cannot read the properties of " + type.getTypeName() + ", so they are not in the "
                + "contract: " + e);
            properties.clear();
        }
        return properties;
    }

    /** Returns the property types of the public one-parameter methods of a prefix the class path declares. */
    private Map<String, Type> methods(Class<?> type, String prefix) {
        List<Method> methods = new ArrayList<>();
        for (Method method : type.getMethods()) {
            String name = method.getName();
            if (name.length() > prefix.length() && name.startsWith(prefix) && method.getParameterCount() == 1
                && !Modifier.isStatic(method.getModifiers()) && !method.isSynthetic()
                && classes.defines(method.getDeclaringClass())) {
                methods.add(method);
            }
        }
        // Overloads in a stable order: the first parameter type by name wins.
        methods.sort(Comparator.comparing(Method::getName)
            .thenComparing(method -> method.getParameterTypes()[0].getTypeName()));
        Map<String, Type> properties = new LinkedHashMap<>();
        for (Method method : methods) {
            String name = method.getName().substring(prefix.length());
            properties.putIfAbsent(Character.toLowerCase(name.charAt(0)) + name.substring(1),
                method.getGenericParameterTypes()[0]);
        }
        return properties;
    }

    private static boolean settable(Field field) {
        int modifiers = field.getModifiers();
        return !Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers) && !Modifier.isTransient(modifiers)
            && !field.isSynthetic();
    }

    private void warnOnce(Object subject, String message) {
        if (warned.add(subject)) {
            warnings.accept(message);
        }
    }
}
