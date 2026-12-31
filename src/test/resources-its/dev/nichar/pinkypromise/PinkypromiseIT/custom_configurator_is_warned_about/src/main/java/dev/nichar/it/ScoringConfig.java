package dev.nichar.it;

/**
 * How findings are scored, as in facepalm-maven-plugin.
 */
public class ScoringConfig {

    private ScoringStrategy strategy = ScoringStrategy.AVERAGE;

    private int errorThreshold = 80;

    private int warningThreshold = 40;

    @Override
    public String toString() {
        return strategy + " " + errorThreshold + "/" + warningThreshold;
    }
}
