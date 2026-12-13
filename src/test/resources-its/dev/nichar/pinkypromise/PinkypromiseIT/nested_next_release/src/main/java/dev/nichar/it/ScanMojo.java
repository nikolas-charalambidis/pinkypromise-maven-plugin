package dev.nichar.it;

import java.util.List;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Scans, configured as facepalm-maven-plugin is: plugin.xml gives only the types of the parameters, the properties of
 * the beans are in the embedded contract.
 */
@Mojo(name = "scan", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class ScanMojo extends AbstractMojo {

    /** The detection patterns: a nested bean with a list of beans. */
    @Parameter
    private PatternConfig patterns;

    /** How findings are scored: a nested bean with an enum. */
    @Parameter
    private ScoringConfig scoring;

    /** Directories to skip, a list of scalars: nothing to walk. */
    @Parameter
    private List<String> skipDirs;

    @Override
    public void execute() {
        getLog().info("Patterns: " + patterns + ", scoring: " + scoring + ", skipping: " + skipDirs);
    }
}
