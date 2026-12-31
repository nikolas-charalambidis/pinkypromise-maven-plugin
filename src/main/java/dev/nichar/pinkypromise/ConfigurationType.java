/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The type a custom converter reads a parameter's configuration into, configured as {@code <configurationType>} in
 * {@code <configurationTypes>}. The properties of the parameter (and the constants and defaults read with them) are
 * walked from this type instead of the declared one; the parameter line keeps its declared type.
 *
 * <pre>
 * &lt;configurationType&gt;
 *     &lt;parameter&gt;scan.patterns&lt;/parameter&gt;
 *     &lt;type&gt;dev.nichar.facepalm.configurator.PatternConfigConverter$Configuration&lt;/type&gt;
 * &lt;/configurationType&gt;
 * </pre>
 */
public class ConfigurationType {

    /** The parameter, as {@code goal.parameter}, e.g. {@code scan.patterns}. */
    private String parameter;

    /**
     * The fully qualified name of the class the converter reads; a nested class as {@code Outer$Inner} or
     * {@code Outer.Inner}.
     */
    private String type;

    /**
     * Creates an empty mapping, for the Maven configuration.
     */
    public ConfigurationType() {
        // Filled by the Maven configurator.
    }

    /**
     * Creates a mapping.
     *
     * @param parameter the parameter, as {@code goal.parameter}
     * @param type the class the converter reads
     */
    public ConfigurationType(String parameter, String type) {
        this.parameter = parameter;
        this.type = type;
    }

    /**
     * Returns the parameter.
     *
     * @return the parameter, as {@code goal.parameter}
     */
    public String getParameter() {
        return parameter;
    }

    /**
     * Returns the type.
     *
     * @return the class the converter reads
     */
    public String getType() {
        return type;
    }

    /**
     * Checks that the parameter and the type are set.
     *
     * @throws IllegalArgumentException when one is missing
     */
    public void validate() {
        if (parameter == null || parameter.isBlank()) {
            throw new IllegalArgumentException("A <configurationType> needs a <parameter>, e.g. scan.patterns");
        }
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("The <configurationType> of '" + parameter.strip()
                + "' needs a <type>: the class its converter reads");
        }
    }

    /**
     * Validates the mappings and returns them by parameter.
     *
     * @param configurationTypes the configured mappings
     * @return the type name by parameter name, stripped, in configuration order
     * @throws IllegalArgumentException when a mapping misses its parameter or type, or a parameter is mapped twice
     */
    public static Map<String, String> byParameter(List<ConfigurationType> configurationTypes) {
        Map<String, String> byParameter = new LinkedHashMap<>();
        for (ConfigurationType configurationType : configurationTypes) {
            configurationType.validate();
            String name = configurationType.parameter.strip();
            if (byParameter.putIfAbsent(name, configurationType.type.strip()) != null) {
                throw new IllegalArgumentException("The parameter '" + name + "' has more than one "
                    + "<configurationType>; keep one");
            }
        }
        return byParameter;
    }

    /**
     * Returns the names of the mapped parameters, e.g. to tell which parameters a custom configurator does not hide.
     *
     * @param configurationTypes the configured mappings
     * @return the parameter names, as {@code goal.parameter}
     * @throws IllegalArgumentException when a mapping is invalid ({@link #byParameter(List)})
     */
    public static Set<String> parameters(List<ConfigurationType> configurationTypes) {
        return byParameter(configurationTypes).keySet();
    }

    @Override
    public String toString() {
        return parameter + " -> " + type;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ConfigurationType other && Objects.equals(parameter, other.parameter)
            && Objects.equals(type, other.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(parameter, type);
    }
}
