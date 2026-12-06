package dev.nichar.it;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Greets.
 */
@Mojo(name = "greet", defaultPhase = LifecyclePhase.VALIDATE, threadSafe = true)
public class GreetMojo extends AbstractMojo {

    /** Who to greet. In 1.0.0 the property was "name". */
    @Parameter(property = "greet.name", defaultValue = "World")
    private String name;

    /** The greeting, new in 1.1.0. */
    @Parameter(property = "greet.greeting", defaultValue = "Hello")
    private String greeting;

    /** Skips the greeting. */
    @Parameter(property = "greet.skip", defaultValue = "false")
    private boolean skip;

    @Override
    public void execute() {
        if (!skip) {
            getLog().info(greeting + ", " + name);
        }
    }
}
