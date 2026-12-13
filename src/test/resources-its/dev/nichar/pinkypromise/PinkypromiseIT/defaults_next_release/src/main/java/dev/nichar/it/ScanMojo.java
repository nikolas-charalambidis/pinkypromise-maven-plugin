package dev.nichar.it;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Scans, configured as facepalm-maven-plugin is: the defaults of the properties of its beans are field initializers,
 * which plugin.xml does not have; the embedded contract has them.
 */
@Mojo(name = "scan", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class ScanMojo extends AbstractMojo {

    /** How findings are scored: thresholds and an enum. */
    @Parameter
    private ScoringConfig scoring;

    /** How findings are evaluated: lists and sets of strings, and a file. */
    @Parameter
    private EvaluatorConfig evaluators;

    /** A bean without a no-arg constructor: its properties have no defaults. */
    @Parameter
    private PostProcessorConfig postProcessing;

    @Override
    public void execute() {
        getLog().info("Scoring: " + scoring + ", evaluators: " + evaluators + ", post-processing: " + postProcessing);
    }
}
