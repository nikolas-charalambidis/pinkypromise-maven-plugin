package dev.nichar.it;

/**
 * A compiled pattern, as in facepalm-maven-plugin: final fields only.
 */
public class SecretPattern {

    private final String name;

    private final String regex;

    public SecretPattern(final String name, final String regex) {
        this.name = name;
        this.regex = regex;
    }

    @Override
    public String toString() {
        return name + "=" + regex;
    }
}
