/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parameter type changes that existing XML configurations and {@code -D} properties do not notice: a primitive and
 * its wrapper, and the collection interfaces among each other. Everything else is breaking.
 */
final class TypeCompatibility {

    /** Groups of types that take the same configuration. */
    private static final List<Set<String>> GROUPS = List.of(
        Set.of("boolean", "java.lang.Boolean"),
        Set.of("byte", "java.lang.Byte"),
        Set.of("short", "java.lang.Short"),
        Set.of("int", "java.lang.Integer"),
        Set.of("long", "java.lang.Long"),
        Set.of("float", "java.lang.Float"),
        Set.of("double", "java.lang.Double"),
        Set.of("char", "java.lang.Character"),
        Set.of("java.util.List", "java.util.Set", "java.util.Collection", "java.util.SortedSet",
            "java.util.ArrayList", "java.util.LinkedHashSet", "java.util.HashSet", "java.util.TreeSet"),
        Set.of("java.util.Map", "java.util.HashMap", "java.util.LinkedHashMap", "java.util.TreeMap",
            "java.util.SortedMap"));

    /** Widening of primitives and wrappers that still accepts every old value. */
    private static final Map<String, Set<String>> WIDENING = Map.of(
        "int", Set.of("long", "java.lang.Long"),
        "java.lang.Integer", Set.of("long", "java.lang.Long"),
        "float", Set.of("double", "java.lang.Double"),
        "java.lang.Float", Set.of("double", "java.lang.Double"));

    private TypeCompatibility() {
    }

    /**
     * Tells whether a parameter type change keeps every existing configuration valid.
     *
     * @param from the old type
     * @param to the new type
     * @return {@code true} when compatible
     */
    static boolean compatible(String from, String to) {
        String a = erase(from);
        String b = erase(to);
        if (a.equals(b)) {
            return true;
        }
        for (Set<String> group : GROUPS) {
            if (group.contains(a) && group.contains(b)) {
                return true;
            }
        }
        return WIDENING.getOrDefault(a, Set.of()).contains(b);
    }

    /** Removes generic arguments: plugin.xml can contain {@code java.util.List<java.lang.String>}. */
    private static String erase(String type) {
        int angle = type.indexOf('<');
        return (angle >= 0 ? type.substring(0, angle) : type).strip();
    }
}
