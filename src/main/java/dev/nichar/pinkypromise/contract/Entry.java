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
 * One line of the contract: a plugin, a goal or a parameter, with its attributes in a stable order.
 *
 * @param kind the kind of the entry
 * @param name the name: the plugin's artifactId, the goal, or {@code goal.parameter}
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
     * identity, so a renamed artifactId is not reported as a removed and an added plugin.
     *
     * @return the identity
     */
    public String id() {
        return kind == Kind.PLUGIN ? kind.keyword() : kind.keyword() + " " + name;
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
