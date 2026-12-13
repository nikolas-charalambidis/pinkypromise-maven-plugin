package dev.nichar.it;

import java.util.List;
import java.util.Set;

/**
 * The detection patterns, as in facepalm-maven-plugin.
 */
public class PatternConfig {

    /** Additional patterns, appended to the built-in ones. */
    private List<CustomPattern> overrides;

    /** Names of built-in patterns to disable. */
    private Set<String> disabledPatterns;

    /** The patterns in effect, computed: transient, so not configuration. */
    private transient List<CustomPattern> activePatterns;

    public void setOverrides(final List<CustomPattern> overrides) {
        this.overrides = overrides;
        activePatterns = null;
    }

    @Override
    public String toString() {
        return overrides + " without " + disabledPatterns;
    }
}
