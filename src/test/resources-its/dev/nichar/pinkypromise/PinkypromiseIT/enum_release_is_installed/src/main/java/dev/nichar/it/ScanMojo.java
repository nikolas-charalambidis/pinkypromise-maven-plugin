package dev.nichar.it;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Scores.
 */
@Mojo(name = "scan", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class ScanMojo extends AbstractMojo {

    /** How risk and confidence combine. */
    @Parameter(property = "scoring.strategy", defaultValue = "AVERAGE")
    private ScoringStrategy scoringStrategy;

    @Override
    public void execute() {
        getLog().info("Score: " + scoringStrategy.calculate(50, 50));
    }
}
