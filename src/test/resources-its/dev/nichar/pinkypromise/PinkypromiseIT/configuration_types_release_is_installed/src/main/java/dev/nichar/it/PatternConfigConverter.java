package dev.nichar.it;

import java.util.List;
import java.util.Set;

/**
 * Stands for facepalm-maven-plugin's PatternConfigConverter, a custom converter that reads the POM configuration of
 * patterns into its nested Configuration and builds a PatternConfig from it. The fixture leaves out the converter
 * wiring: pinkypromise only needs the type it reads, mapped with configurationTypes.
 */
public final class PatternConfigConverter {

    private PatternConfigConverter() {
    }

    /** What the POM configures. */
    public static class Configuration {

        private List<CustomPatternConfig> overrides;

        private Set<String> disabledPatterns;

        @Override
        public String toString() {
            return overrides + " without " + disabledPatterns;
        }
    }
}
