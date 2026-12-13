package dev.nichar.it;

import java.util.List;

/**
 * A custom detection pattern, as in facepalm-maven-plugin. Since 1.1.0 multiLine is renamed to multiline (major), and
 * description is new (minor).
 */
public class CustomPattern {

    private String name;

    private String regex;

    private Integer risk;

    private Integer confidence;

    private boolean multiline;

    private String description;

    /** Variants with their own regex: a cycle, walked once. */
    private List<CustomPattern> variants;

    @Override
    public String toString() {
        return name + "=" + regex + " (" + risk + "/" + confidence + ", " + multiline + ", " + description + ", " + variants + ")";
    }
}
