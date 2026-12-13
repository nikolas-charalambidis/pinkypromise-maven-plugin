/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One line of the contract: a plugin, a goal, a parameter or a line of an extra section, with its attributes in a
 * stable order.
 *
 * @param kind the kind of the entry
 * @param name the name: the plugin's artifactId, the goal, {@code goal.parameter}, or the first word after the section
 * name of a section line, e.g. {@code "AWS Access Key"}
 * @param attributes the attributes that are set, in the order they are written
 */
public record Entry(Kind kind, String name, Map<String, String> attributes) {

    /**
     * Creates an entry with an unmodifiable copy of the attributes.
     */
    public Entry {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        attributes = Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
    }

    /**
     * Returns the identity of the entry, used to match it between two contracts. The plugin entry has a fixed
     * identity, so a renamed artifactId is not reported as a removed and an added plugin. A section line is identified
     * by its section and its name, written {@code section/name}, so it never matches a line of a built-in kind.
     *
     * @return the identity
     */
    public String id() {
        if (kind.section()) {
            return kind.keyword() + "/" + name;
        }
        return Kind.PLUGIN.equals(kind) ? kind.keyword() : kind.keyword() + " " + name;
    }

    /**
     * Returns an attribute.
     *
     * @param key the attribute key
     * @return the value, or {@code null} when it is not set
     */
    public String get(String key) {
        return attributes.get(key);
    }
}
