package dev.nichar.it;

import java.util.List;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Waves, also without a project.
 */
@Mojo(name = "wave", requiresProject = false)
public class WaveMojo extends AbstractMojo {

    /** The hands to wave with; mandatory. */
    @Parameter(required = true)
    private List<String> hands;

    @Override
    public void execute() {
        getLog().info("Waving with " + hands);
    }
}
