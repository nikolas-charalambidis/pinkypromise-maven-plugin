package dev.nichar.it;

import java.util.List;

/**
 * A custom detection pattern, as in facepalm-maven-plugin.
 */
public class CustomPattern {

    private String name;

    private String regex;

    private Integer risk;

    private Integer confidence;

    private boolean multiLine;

    /** Variants with their own regex: a cycle, walked once. */
    private List<CustomPattern> variants;

    @Override
    public String toString() {
        return name + "=" + regex + " (" + risk + "/" + confidence + ", " + multiLine + ", " + variants + ")";
    }
}
