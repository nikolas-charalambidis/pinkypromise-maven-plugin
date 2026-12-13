/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The kinds of lines and the attribute keys a contract can carry. A key or kind a contract cannot carry says nothing
 * about the plugin: its absence is not "not set". So a key or kind that only one of two contracts can carry is not
 * compared.
 *
 * <p>
 * The plugin descriptor provides {@link #DESCRIPTOR}. An embedded contract declares its schema in comment lines, one
 * per kind, so a newer pinkypromise knows what an older one could write:
 * </p>
 *
 * <pre>
 * # keys param: alias type required property expression default deprecated
 * </pre>
 *
 * <p>
 * A future contract part that a plugin descriptor cannot show gets a new key or a new kind of line, so the schema
 * tells it apart.
 * </p>
 *
 * @param keys the attribute keys by kind; a kind that is not there cannot be carried at all
 */
public record Schema(Map<Kind, Set<String>> keys) {

    /**
     * The keys of a plugin descriptor ({@code META-INF/maven/plugin.xml}), the keys {@code pinkypromise:dump} writes.
     */
    public static final Schema DESCRIPTOR = new Schema(Map.of(
        Kind.PLUGIN, ordered("goalPrefix", "requiredJavaVersion", "requiredMavenVersion"),
        Kind.GOAL, ordered("phase", "requiresProject", "aggregator", "threadSafe", "requiresDependencyResolution",
            "requiresDependencyCollection", "requiresOnline", "executePhase", "executeGoal", "executeLifecycle",
            "inheritedByDefault", "requiresDirectInvocation", "instantiationStrategy", "deprecated"),
        Kind.PARAM, ordered("alias", "type", "required", "property", "expression", "default", "deprecated")));

    /** The prefix of a schema comment line. */
    static final String PREFIX = "# keys ";

    /**
     * Creates a schema with an unmodifiable copy of the keys, which keeps their order.
     */
    public Schema {
        Map<Kind, Set<String>> copy = new TreeMap<>();
        keys.forEach((kind, set) -> copy.put(kind, Collections.unmodifiableSet(new LinkedHashSet<>(set))));
        keys = Collections.unmodifiableMap(copy);
    }

    /**
     * Tells whether a contract of this schema can carry lines of a kind.
     *
     * @param kind the kind
     * @return {@code true} when it can
     */
    public boolean has(Kind kind) {
        return keys.containsKey(kind);
    }

    /**
     * Tells whether a contract of this schema can carry a key.
     *
     * @param kind the kind of the line
     * @param key the attribute key
     * @return {@code true} when it can
     */
    public boolean has(Kind kind, String key) {
        return has(kind) && keys.get(kind).contains(key);
    }

    /**
     * Tells whether lines of a kind compare between contracts of this and another schema: both can carry them, or
     * neither declares them (lines of a kind unknown to both are compared, and so reported).
     *
     * @param other the other schema
     * @param kind the kind
     * @return {@code false} when only one of the schemas can carry the kind
     */
    public boolean comparable(Schema other, Kind kind) {
        return has(kind) == other.has(kind);
    }

    /**
     * Tells whether a key compares between contracts of this and another schema: both can carry it, or neither
     * declares it (a key unknown to both is compared, and so reported as major).
     *
     * @param other the other schema
     * @param kind the kind of the line
     * @param key the attribute key
     * @return {@code false} when only one of the schemas can carry the kind or the key
     */
    public boolean comparable(Schema other, Kind kind, String key) {
        return comparable(other, kind) && has(kind, key) == other.has(kind, key);
    }

    /**
     * Returns this schema with one more key.
     *
     * @param kind the kind of the line
     * @param key the attribute key, written after the keys the kind has
     * @return the extended schema
     */
    public Schema with(Kind kind, String key) {
        Map<Kind, Set<String>> copy = new TreeMap<>(keys);
        Set<String> set = new LinkedHashSet<>(copy.getOrDefault(kind, Set.of()));
        set.add(key);
        copy.put(kind, set);
        return new Schema(copy);
    }

    /**
     * Returns this schema with one more kind of line, whose keys are not declared, so all of them compare. An extra
     * section ({@link Kind#section(String)}) is such a kind.
     *
     * @param kind the kind
     * @return the extended schema, or this schema when it has the kind already
     */
    public Schema with(Kind kind) {
        if (has(kind)) {
            return this;
        }
        Map<Kind, Set<String>> copy = new TreeMap<>(keys);
        copy.put(kind, Set.of());
        return new Schema(copy);
    }

    /**
     * Formats the schema as comment lines, one per kind, each ending with a line feed.
     *
     * @return e.g. {@code # keys goal: phase requiresProject}
     */
    public String format() {
        StringBuilder out = new StringBuilder();
        keys.forEach((kind, set) -> {
            out.append(PREFIX).append(kind.keyword()).append(':');
            set.forEach(key -> out.append(' ').append(key));
            out.append('\n');
        });
        return out.toString();
    }

    /**
     * Parses the schema comment lines of a contract file.
     *
     * @param text the contract file content
     * @return the schema, or {@code null} when the file declares none, e.g. a contract file written by
     * {@code pinkypromise:dump}
     */
    public static Schema parse(String text) {
        Map<Kind, Set<String>> keys = new TreeMap<>();
        boolean declared = false;
        for (String line : text.split("\\R")) {
            if (!line.startsWith(PREFIX)) {
                continue;
            }
            declared = true;
            String declaration = line.substring(PREFIX.length());
            int colon = declaration.indexOf(':');
            String keyword = (colon < 0 ? declaration : declaration.substring(0, colon)).strip();
            Kind kind = kind(keyword);
            if (kind != null) {
                Set<String> set = keys.computeIfAbsent(kind, k -> new LinkedHashSet<>());
                if (colon >= 0) {
                    for (String key : declaration.substring(colon + 1).strip().split("\\s+")) {
                        if (!key.isEmpty()) {
                            set.add(key);
                        }
                    }
                }
            }
        }
        return declared ? new Schema(keys) : null;
    }

    /**
     * Returns the built-in kind of a keyword, or {@code null} for a kind this pinkypromise does not know. Extra
     * sections are never declared in a schema comment line.
     */
    private static Kind kind(String keyword) {
        return Kind.isBuiltIn(keyword) ? Kind.ofKeyword(keyword) : null;
    }

    private static Set<String> ordered(String... keys) {
        return new LinkedHashSet<>(List.of(keys));
    }
}
