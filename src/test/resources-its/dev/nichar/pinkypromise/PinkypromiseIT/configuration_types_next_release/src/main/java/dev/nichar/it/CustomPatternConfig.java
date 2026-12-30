package dev.nichar.it;

/**
 * A custom pattern as the converter reads it, as in facepalm-maven-plugin. Since 1.1.0 multiLine is renamed to
 * multiline (major), and description is new (minor).
 */
public class CustomPatternConfig {

    private String name;

    private String regex;

    private Integer risk;

    private Integer confidence;

    private boolean multiline;

    private String description;

    @Override
    public String toString() {
        return name + "=" + regex + " (" + risk + "/" + confidence + ", " + multiline + ", " + description + ")";
    }
}
