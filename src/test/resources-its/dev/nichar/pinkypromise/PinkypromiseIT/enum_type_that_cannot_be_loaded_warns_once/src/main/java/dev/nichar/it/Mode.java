package dev.nichar.it;

import java.util.Map;
import org.apache.maven.plugin.ContextEnabled;

/**
 * Implements an interface of maven-plugin-api, which is provided: the runtime class path lacks it, so the class cannot
 * be loaded from it.
 */
public enum Mode implements ContextEnabled {

    FAST,

    SLOW;

    @Override
    @SuppressWarnings("rawtypes")
    public void setPluginContext(final Map pluginContext) {
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Map getPluginContext() {
        return Map.of();
    }
}
