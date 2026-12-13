/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.policy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal JSON parser for the GitHub Actions event file, so the plugin needs no JSON library at runtime.
 *
 * <p>
 * Objects become maps, arrays lists, strings strings and {@code null} {@code null}; numbers, {@code true} and
 * {@code false} stay their token text, as the policy reads only strings.
 * </p>
 */
final class EventJson {

    /** The document. */
    private final String text;

    /** The position of the next character to read. */
    private int pos;

    private EventJson(String text) {
        this.text = text;
    }

    /**
     * Parses a JSON document.
     *
     * @param text the document
     * @return its value
     * @throws IllegalArgumentException when the document is no valid JSON
     */
    static Object parse(String text) {
        EventJson parser = new EventJson(text);
        Object value = parser.value();
        parser.skipWhitespace();
        if (parser.pos < text.length()) {
            throw parser.error("unexpected content");
        }
        return value;
    }

    /**
     * Returns the string at a path of object keys.
     *
     * @param root the parsed document
     * @param keys the keys, outermost first
     * @return the string (a number or boolean as its token text), or {@code null} when a key is missing or the
     * value is an object, an array or {@code null}
     */
    static String string(Object root, String... keys) {
        Object node = root;
        for (String key : keys) {
            node = node instanceof Map<?, ?> map ? map.get(key) : null;
        }
        return node instanceof String string ? string : null;
    }

    private Object value() {
        skipWhitespace();
        if (pos >= text.length()) {
            throw error("unexpected end");
        }
        return switch (text.charAt(pos)) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            default -> literal();
        };
    }

    private Map<String, Object> object() {
        expect('{');
        Map<String, Object> members = new HashMap<>();
        if (consume('}')) {
            return members;
        }
        do {
            skipWhitespace();
            String key = string();
            expect(':');
            members.put(key, value());
        } while (consume(','));
        expect('}');
        return members;
    }

    private List<Object> array() {
        expect('[');
        List<Object> elements = new ArrayList<>();
        if (consume(']')) {
            return elements;
        }
        do {
            elements.add(value());
        } while (consume(','));
        expect(']');
        return elements;
    }

    private String string() {
        if (next() != '"') {
            throw error("expected a string");
        }
        StringBuilder out = new StringBuilder();
        for (char c = next(); c != '"'; c = next()) {
            out.append(c == '\\' ? escaped() : c);
        }
        return out.toString();
    }

    private char escaped() {
        char c = next();
        return switch (c) {
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> {
                if (pos + 4 > text.length()) {
                    throw error("unexpected end");
                }
                pos += 4;
                yield (char) Integer.parseInt(text.substring(pos - 4, pos), 16);
            }
            default -> c;
        };
    }

    /** Reads a number, {@code true}, {@code false} or {@code null}. */
    private String literal() {
        int start = pos;
        while (pos < text.length() && isLiteral(text.charAt(pos))) {
            pos++;
        }
        if (start == pos) {
            throw error("unexpected character '" + text.charAt(pos) + "'");
        }
        String token = text.substring(start, pos);
        return "null".equals(token) ? null : token;
    }

    private static boolean isLiteral(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == '+' || c == '.';
    }

    private char next() {
        if (pos >= text.length()) {
            throw error("unexpected end");
        }
        return text.charAt(pos++);
    }

    /** Skips whitespace, then reads the character when it is the next one. */
    private boolean consume(char c) {
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    private void expect(char c) {
        if (!consume(c)) {
            throw error("expected '" + c + "'");
        }
    }

    private void skipWhitespace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException("Invalid JSON at offset " + pos + ": " + message);
    }
}
