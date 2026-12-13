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

    /** Who to greet. */
    @Parameter(property = "greet.name", defaultValue = "World")
    private String name;

    /** The greeting, new in 1.1.0: a minor change. */
    @Parameter(property = "greet.greeting", defaultValue = "Hello")
    private String greeting;

    @Override
    public void execute() {
        getLog().info(greeting + ", " + name);
    }
}
