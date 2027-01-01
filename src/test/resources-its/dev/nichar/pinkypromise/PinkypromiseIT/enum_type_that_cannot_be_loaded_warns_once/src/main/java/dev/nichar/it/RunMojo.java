package dev.nichar.it;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

@Mojo(name = "run", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class RunMojo extends AbstractMojo {

    /** How to run. */
    @Parameter(property = "run.mode", defaultValue = "FAST")
    private Mode mode;

    @Override
    public void execute() {
        getLog().info("Mode: " + mode);
    }
}
