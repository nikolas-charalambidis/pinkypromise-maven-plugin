/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

/**
 * Formats GitHub Actions workflow commands, e.g. {@code ::error file=a.txt,line=3,title=T::message}, which GitHub
 * shows as annotations. See
 * <a href="https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-commands">workflow commands</a>.
 */
final class WorkflowCommand {

    private WorkflowCommand() {
    }

    /**
     * Formats an annotation command.
     *
     * @param command {@code error}, {@code warning} or {@code notice}
     * @param file the file to annotate, relative to the workspace, or {@code null} for none
     * @param line the 1-based line in the file; used only with a file
     * @param title the title of the annotation
     * @param message the message
     * @return the command line
     */
    static String format(String command, String file, int line, String title, String message) {
        StringBuilder out = new StringBuilder("::").append(command).append(' ');
        if (file != null) {
            out.append("file=").append(property(file)).append(",line=").append(line).append(',');
        }
        return out.append("title=").append(property(title)).append("::").append(data(message)).toString();
    }

    /** Escapes the message: percent signs and line breaks. */
    static String data(String text) {
        return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A");
    }

    /** Escapes a property value: like the message, and also colons and commas, which separate properties. */
    static String property(String text) {
        return data(text).replace(":", "%3A").replace(",", "%2C");
    }
}
