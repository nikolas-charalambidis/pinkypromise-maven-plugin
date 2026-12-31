package dev.nichar.it;

import java.util.List;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Scans, configured through a custom configurator as facepalm-maven-plugin is. The configurator is only declared:
 * pinkypromise reads plugin.xml and the classes, and never runs the goal.
 */
@Mojo(name = "scan", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true, configurator = "comma-separated")
public class ScanMojo extends AbstractMojo {

    /** How findings are scored: a nested bean, which a converter of the configurator may read differently. */
    @Parameter
    private ScoringConfig scoring;

    /** Directories to skip, a list of scalars: nothing to walk. */
    @Parameter
    private List<String> skipDirs;

    @Override
    public void execute() {
        getLog().info("Scoring: " + scoring + ", skipping: " + skipDirs);
    }
}
