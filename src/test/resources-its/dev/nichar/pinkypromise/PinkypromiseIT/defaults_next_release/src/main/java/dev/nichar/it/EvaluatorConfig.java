package dev.nichar.it;

import java.io.File;
import java.util.List;
import java.util.Set;

/**
 * How findings are evaluated, as in facepalm-maven-plugin.
 */
public class EvaluatorConfig {

    /** Iterates in another order on every run: written sorted. */
    private Set<String> highRiskExtensions = Set.of(".env", ".properties", ".yml", ".yaml");

    /** Written in order. */
    private List<String> testPathMarkers = List.of("test", "mock", "spec");

    /** Written with / on every OS. */
    private File reportDir = new File("target/facepalm");

    /** No default. */
    private String interpolationPattern;

    @Override
    public String toString() {
        return highRiskExtensions + " " + testPathMarkers + " " + reportDir + " " + interpolationPattern;
    }
}
