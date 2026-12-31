package dev.nichar.it;

/**
 * A custom pattern as the converter reads it, as in facepalm-maven-plugin.
 */
public class CustomPatternConfig {

    private String name;

    private String regex;

    private Integer risk;

    private Integer confidence;

    private boolean multiLine;

    @Override
    public String toString() {
        return name + "=" + regex + " (" + risk + "/" + confidence + ", " + multiLine + ")";
    }
}
