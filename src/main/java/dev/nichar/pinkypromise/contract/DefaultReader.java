/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.io.File;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Reads the initial values of the properties of a bean, the {@code default} of its {@link Kind#PROPERTY} lines: Maven
 * creates the bean with its no-arg constructor and sets only the properties the POM configures, so what the
 * constructor and the field initializers leave in the others is their default.
 *
 * <p>
 * A bean is created once, with its no-arg constructor of any visibility, with the thread context class loader set to
 * that of the {@link ProjectClasses}. The value of a property is that of its field, or, for a property without a field
 * (setter only), that of its getter {@code get<Name>} or {@code is<Name>}, of any visibility and without parameters.
 * </p>
 * <p>
 * Unlike the rest of the contract, this runs code of the plugin: the static initializers and the constructors of its
 * beans, and the getters of setter-only properties. A bean that is abstract, has no no-arg constructor, or whose
 * class or constructor fails is reported to the warning sink once and has no defaults; a getter that fails gives no
 * default for its property, with a warning. The build never fails for it.
 * </p>
 * <p>
 * A value is written as a POM sets it ({@link #format(Object)}): a scalar as its text, a collection or an array of
 * scalars comma-separated. A {@code null} value, a bean, a map, or a text with a line break has no default.
 * </p>
 */
final class DefaultReader {

    /** The classes of the plugin and its runtime dependencies. */
    private final ProjectClasses classes;

    /** Receives one message per bean that cannot be created and per getter that fails. */
    private final Consumer<String> warnings;

    /** The defaults of each bean read so far by property name, empty for a bean that cannot be created. */
    private final Map<Class<?>, Map<String, String>> defaultsByType = new HashMap<>();

    /**
     * Creates a reader.
     *
     * @param classes the classes of the plugin and its runtime dependencies
     * @param warnings receives one message per bean that cannot be created and per getter that fails
     */
    DefaultReader(ProjectClasses classes, Consumer<String> warnings) {
        this.classes = classes;
        this.warnings = warnings;
    }

    /**
     * Returns the defaults of the properties of a bean.
     *
     * @param bean the bean class, of the class path
     * @param properties the names of its properties
     * @return the default of each property that has one, by name; empty when the bean cannot be created
     */
    Map<String, String> read(Class<?> bean, Set<String> properties) {
        return defaultsByType.computeIfAbsent(bean, type -> withContextLoader(() -> readDefaults(type, properties)));
    }

    private Map<String, String> readDefaults(Class<?> bean, Set<String> properties) {
        Object instance;
        try {
            instance = instantiate(bean);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warnings.accept("Cannot create " + bean.getTypeName() + " with its no-arg constructor, so the defaults of "
                + "its properties are not in the contract: " + cause(e));
            return Map.of();
        }
        Map<String, String> defaults = new TreeMap<>();
        for (String property : properties) {
            try {
                String value = format(value(bean, instance, property));
                if (value != null) {
                    defaults.put(property, value);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                warnings.accept("Cannot read the default of " + property + " in " + bean.getTypeName() + ", so it is "
                    + "not in the contract: " + cause(e));
            }
        }
        return defaults;
    }

    /** Returns what failed: the exception a constructor, getter or static initializer threw, else the error. */
    private static Throwable cause(Throwable e) {
        boolean wrapped = e instanceof InvocationTargetException || e instanceof ExceptionInInitializerError;
        return wrapped && e.getCause() != null ? e.getCause() : e;
    }

    /** Creates a bean with its no-arg constructor, which also initializes its class. */
    private static Object instantiate(Class<?> bean) throws ReflectiveOperationException {
        if (bean.isInterface() || Modifier.isAbstract(bean.getModifiers())) {
            throw new InstantiationException("it is abstract");
        }
        Constructor<?> constructor;
        try {
            constructor = bean.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodException("it has no no-arg constructor");
        }
        return accessible(constructor).newInstance();
    }

    /** Returns the value of a property: its field, else its getter; {@code null} when it has neither. */
    private Object value(Class<?> bean, Object instance, String property) throws ReflectiveOperationException {
        String suffix = Character.toUpperCase(property.charAt(0)) + property.substring(1);
        Method getter = null;
        for (Class<?> c = bean; c != null && classes.defines(c); c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.getName().equals(property) && !Modifier.isStatic(field.getModifiers())) {
                    return accessible(field).get(instance);
                }
            }
            for (Method method : c.getDeclaredMethods()) {
                if (getter == null && method.getParameterCount() == 0 && !Modifier.isStatic(method.getModifiers())
                    && (method.getName().equals("get" + suffix) || method.getName().equals("is" + suffix))) {
                    getter = method;
                }
            }
        }
        return getter != null ? accessible(getter).invoke(instance) : null;
    }

    private static <T extends AccessibleObject> T accessible(T member) {
        member.setAccessible(true);
        return member;
    }

    /**
     * Formats a value the way a POM sets it, or returns {@code null} when it has no textual form:
     * <ul>
     * <li>A string, character, boolean or JDK number: its text, e.g. {@code 80}, {@code 0.5} or {@code true}.</li>
     * <li>An enum constant: its name.</li>
     * <li>A file or path: as written, with {@code /} as the separator on every OS.</li>
     * <li>A list or an array of scalars: the elements comma-separated in order, e.g. {@code test,mock,spec}; any other
     * collection, such as a set, sorted, as its order is not part of its value. Empty: the empty text.</li>
     * <li>{@code null}, a map, a bean, a collection with a {@code null} or a non-scalar element, and a text with a line
     * break: {@code null}.</li>
     * </ul>
     *
     * @param value the value
     * @return the text, or {@code null}
     */
    static String format(Object value) {
        if (value instanceof Collection<?> collection) {
            return join(collection, !(collection instanceof List<?>));
        }
        if (value != null && value.getClass().isArray()) {
            List<Object> elements = new ArrayList<>();
            for (int i = 0; i < Array.getLength(value); i++) {
                elements.add(Array.get(value, i));
            }
            return join(elements, false);
        }
        return scalar(value);
    }

    private static String join(Collection<?> elements, boolean sorted) {
        List<String> texts = new ArrayList<>(elements.size());
        for (Object element : elements) {
            String text = scalar(element);
            if (text == null) {
                return null;
            }
            texts.add(text);
        }
        if (sorted) {
            texts.sort(null);
        }
        return String.join(",", texts);
    }

    private static String scalar(Object value) {
        String text = null;
        if (value instanceof Enum<?> constant) {
            text = constant.name();
        } else if (value instanceof File file) {
            text = file.getPath().replace(File.separatorChar, '/');
        } else if (value instanceof Path path) {
            text = path.toString().replace(path.getFileSystem().getSeparator(), "/");
        } else if (value instanceof String || value instanceof Character || value instanceof Boolean
            || value instanceof Number && value.getClass().getClassLoader() == null) {
            text = value.toString();
        }
        return text == null || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0 ? null : text;
    }

    /** Runs code of the plugin with the thread context class loader set to that of the project, then restores it. */
    private <T> T withContextLoader(Supplier<T> action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(classes.loader());
        try {
            return action.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }
}
