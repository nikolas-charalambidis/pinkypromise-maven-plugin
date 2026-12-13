package dev.nichar.it;

/**
 * How findings are scored, as in facepalm-maven-plugin.
 */
public class ScoringConfig {

    private ScoringStrategy strategy = ScoringStrategy.WEIGHTED_QUADRATIC;

    private int errorThreshold = 80;

    private int warningThreshold = 40;

    private boolean failOnError = true;

    @Override
    public String toString() {
        return strategy + " " + errorThreshold + "/" + warningThreshold + " " + failOnError;
    }
}
