/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The user-facing contract of a Maven plugin: the plugin line, then each goal followed by its editable parameters.
 *
 * @param entries the entries in contract order
 * @param schema the kinds and keys the source of the contract can carry
 */
public record Contract(List<Entry> entries, Schema schema) {

    /**
     * Creates a contract with an unmodifiable copy of the entries.
     */
    public Contract {
        entries = List.copyOf(entries);
        Objects.requireNonNull(schema, "schema");
    }

    /**
     * Creates a contract with the keys of a plugin descriptor.
     *
     * @param entries the entries in contract order
     */
    public Contract(List<Entry> entries) {
        this(entries, Schema.DESCRIPTOR);
    }

    /**
     * Returns the entries by their identity, in contract order.
     *
     * @return the entries keyed by {@link Entry#id()}
     */
    public Map<String, Entry> byId() {
        Map<String, Entry> map = new LinkedHashMap<>();
        for (Entry entry : entries) {
            map.put(entry.id(), entry);
        }
        return map;
    }
}
