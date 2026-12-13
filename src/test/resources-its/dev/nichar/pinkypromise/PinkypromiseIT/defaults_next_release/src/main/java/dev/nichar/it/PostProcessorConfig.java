package dev.nichar.it;

/**
 * A post-processor without a no-arg constructor: pinkypromise cannot create it, so its properties have no defaults.
 */
public class PostProcessorConfig {

    private String name;

    private int order;

    public PostProcessorConfig(final String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return name + " " + order;
    }
}
