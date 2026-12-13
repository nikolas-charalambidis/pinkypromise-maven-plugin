package dev.nichar.it;

/**
 * How findings are scored, as in facepalm-maven-plugin. Since 1.1.0 errorThreshold is 70 instead of 80 (major).
 */
public class ScoringConfig {

    private ScoringStrategy strategy = ScoringStrategy.WEIGHTED_QUADRATIC;

    private int errorThreshold = 70;

    private int warningThreshold = 40;

    private boolean failOnError = true;

    @Override
    public String toString() {
        return strategy + " " + errorThreshold + "/" + warningThreshold + " " + failOnError;
    }
}
