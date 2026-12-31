package dev.nichar.it;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Scans, configured as facepalm-maven-plugin is: the declared type of patterns is not the type its converter reads.
 */
@Mojo(name = "scan", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class ScanMojo extends AbstractMojo {

    /** The detection patterns, read by PatternConfigConverter into PatternConfigConverter.Configuration. */
    @Parameter
    private PatternConfig patterns;

    @Override
    public void execute() {
        getLog().info("Patterns: " + patterns);
    }
}
