/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The committed contract file: one line per entry, {@code <kind> <name> key=value ...}. Values with whitespace or
 * quotes, and empty values, are quoted; a quote inside is escaped with a backslash, other backslashes are literal (so
 * a quoted value cannot end with a backslash). Lines starting with {@code #} and blank lines are comments; comment
 * lines starting with {@code # keys } declare the {@link Schema} of an embedded contract. A name is quoted the same
 * way, which only the lines of extra sections need ({@link #parseSection(Kind, String)}).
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
        StringBuilder line = new StringBuilder(entry.kind().keyword()).append(' ').append(quote(entry.name()));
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
        List<Entry> entries = parseLines(text, Kind::ofKeyword, entry -> {
            // Lines of the built-in kinds are not checked for duplicates, as before.
        });
        Schema schema = Schema.parse(text);
        return new Contract(entries, schema != null ? schema : Schema.DESCRIPTOR);
    }

    /**
     * Parses the lines of an extra section, {@code <section> <name> key=value...}, e.g.
     * {@code pattern "AWS Access Key" risk=90}. The first word of every line is the section name; the name, quoted
     * when it has whitespace, identifies the line, so it is unique in the section.
     *
     * @param section the kind of the section
     * @param text the section file content; comment lines and blank lines are left out
     * @return the entries, in file order
     * @throws IllegalArgumentException when a line is malformed, has another first word or repeats a name
     */
    public static List<Entry> parseSection(Kind section, String text) {
        Set<String> names = new HashSet<>();
        return parseLines(text, keyword -> {
            if (!section.keyword().equals(keyword)) {
                throw new IllegalArgumentException("expected the section name '" + section.keyword()
                    + "' as the first word, not '" + keyword + "'");
            }
            return section;
        }, entry -> {
            if (!names.add(entry.name())) {
                throw new IllegalArgumentException("'" + entry.name() + "' is in the section more than once");
            }
        });
    }

    private static List<Entry> parseLines(String text, Function<String, Kind> kinds, Consumer<Entry> check) {
        List<Entry> entries = new ArrayList<>();
        int number = 0;
        for (String line : text.split("\\R")) {
            number++;
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            try {
                Entry entry = parseLine(line, kinds);
                check.accept(entry);
                entries.add(entry);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Line " + number + ": " + e.getMessage(), e);
            }
        }
        return entries;
    }

    private static Entry parseLine(String line, Function<String, Kind> kinds) {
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
        return new Entry(kinds.apply(tokens.get(0)), unquote(tokens.get(1)), attributes);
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
