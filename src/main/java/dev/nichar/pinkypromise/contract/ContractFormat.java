/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The committed contract file: one line per entry, {@code <kind> <name> key=value ...}. Values with whitespace or
 * quotes, and empty values, are quoted; a quote inside is escaped with a backslash, other backslashes are literal (so
 * a quoted value cannot end with a backslash). Lines starting with {@code #} and blank lines are comments; comment
 * lines starting with {@code # keys } declare the {@link Schema} of an embedded contract.
 *
 * <pre>
 * plugin facepalm-maven-plugin goalPrefix=facepalm requiredJavaVersion=17 requiredMavenVersion=3.6.3
 * goal scan phase=verify requiresProject=true aggregator=false threadSafe=true
 * param scan.failOnError type=boolean required=false property=failOnError default=true
 * </pre>
 */
public final class ContractFormat {

    /** A value that has to be quoted. */
    private static final Pattern NEEDS_QUOTES = Pattern.compile("[\\s\"]");

    private ContractFormat() {
    }

    /**
     * Formats a contract, one line per entry, each ending with a line feed.
     *
     * @param contract the contract
     * @return the contract lines, without a header
     */
    public static String format(Contract contract) {
        StringBuilder out = new StringBuilder();
        for (Entry entry : contract.entries()) {
            out.append(format(entry)).append('\n');
        }
        return out.toString();
    }

    /**
     * Formats one entry as a contract line.
     *
     * @param entry the entry
     * @return the line, without a line feed
     */
    public static String format(Entry entry) {
        StringBuilder line = new StringBuilder(entry.kind().keyword()).append(' ').append(entry.name());
        entry.attributes().forEach((key, value) -> line.append(' ').append(key).append('=').append(quote(value)));
        return line.toString();
    }

    /**
     * Quotes a value when it contains whitespace or quotes, or is empty. Only quotes are escaped, so regular
     * expressions stay readable; this matches the format of facepalm's original {@code semver-check.py}.
     *
     * @param value the value
     * @return the value as written in the contract file
     */
    public static String quote(String value) {
        if (!value.isEmpty() && !NEEDS_QUOTES.matcher(value).find()) {
            return value;
        }
        return '"' + value.replace("\"", "\\\"") + '"';
    }

    /**
     * Parses a contract file. Its schema comes from its {@code # keys} comment lines; a file without them, e.g. one
     * written by {@code pinkypromise:dump}, has the keys of a plugin descriptor.
     *
     * @param text the file content
     * @return the contract
     * @throws IllegalArgumentException when a line is malformed
     */
    public static Contract parse(String text) {
        List<Entry> entries = new ArrayList<>();
        int number = 0;
        for (String line : text.split("\\R")) {
            number++;
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            try {
                entries.add(parseLine(line));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Line " + number + ": " + e.getMessage(), e);
            }
        }
        Schema schema = Schema.parse(text);
        return new Contract(entries, schema != null ? schema : Schema.DESCRIPTOR);
    }

    private static Entry parseLine(String line) {
        List<String> tokens = tokenize(line);
        if (tokens.size() < 2) {
            throw new IllegalArgumentException("expected '<kind> <name> key=value...': " + line);
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        for (String pair : tokens.subList(2, tokens.size())) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException("expected key=value: " + pair);
            }
            attributes.put(pair.substring(0, eq), unquote(pair.substring(eq + 1)));
        }
        return new Entry(Kind.ofKeyword(tokens.get(0)), tokens.get(1), attributes);
    }

    /** Splits a line at whitespace outside quotes; the tokens keep their quotes. */
    private static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted && c == '\\' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                token.append(c).append(line.charAt(++i));
            } else if (c == '"') {
                quoted = !quoted;
                token.append(c);
            } else if (Character.isWhitespace(c) && !quoted) {
                if (!token.isEmpty()) {
                    tokens.add(token.toString());
                    token.setLength(0);
                }
            } else {
                token.append(c);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("unterminated quote: " + line);
        }
        if (!token.isEmpty()) {
            tokens.add(token.toString());
        }
        return tokens;
    }

    private static String unquote(String value) {
        if (value.length() < 2 || value.charAt(0) != '"' || value.charAt(value.length() - 1) != '"') {
            return value;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < value.length() - 1; i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length() - 1 && value.charAt(i + 1) == '"') {
                c = value.charAt(++i);
            }
            out.append(c);
        }
        return out.toString();
    }
}
