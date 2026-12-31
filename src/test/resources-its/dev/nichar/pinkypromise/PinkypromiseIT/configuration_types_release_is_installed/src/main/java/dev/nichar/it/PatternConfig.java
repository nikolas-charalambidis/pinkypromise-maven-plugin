package dev.nichar.it;

import java.util.List;
import java.util.Set;

/**
 * The declared type of the patterns parameter, as in facepalm-maven-plugin: what the converter builds, with final
 * fields only, so nothing a POM sets directly.
 */
public class PatternConfig {

    private final List<SecretPattern> overrides;

    private final Set<String> disabledPatterns;

    public PatternConfig() {
        this(List.of(), Set.of());
    }

    public PatternConfig(final List<SecretPattern> overrides, final Set<String> disabledPatterns) {
        this.overrides = overrides;
        this.disabledPatterns = disabledPatterns;
    }

    @Override
    public String toString() {
        return overrides + " without " + disabledPatterns;
    }
}
