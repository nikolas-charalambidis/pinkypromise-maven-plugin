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

    /** How often, without a property. */
    @Parameter(defaultValue = "1")
    private int times;

    /** Read-only, so not part of the contract. */
    @Parameter(defaultValue = "internal", readonly = true)
    private String internal;

    @Override
    public void execute() {
        for (int i = 0; i < times; i++) {
            getLog().info("Hello, " + name + " (" + internal + ")");
        }
    }
}
