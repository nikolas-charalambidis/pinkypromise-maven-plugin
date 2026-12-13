/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventJsonTest {

    @Test
    void parsesEveryKindOfValue() {
        Object value = EventJson.parse("""
                                       { "s": "a", "n": -1.5e+3, "t": true, "f": false, "z": null,
                                         "a": [ 1, [], {}, "x" ], "o": { } }
                                       """);

        Map<String, Object> expected = new HashMap<>(Map.of("s", "a", "n", "-1.5e+3", "t", "true", "f", "false",
            "a", List.of("1", List.of(), Map.of(), "x"), "o", Map.of()));
        expected.put("z", null);
        assertThat(value).isEqualTo(expected);
        assertThat(EventJson.parse("[null]")).isEqualTo(Arrays.asList((Object) null));
    }

    @Test
    void decodesEscapes() {
        assertThat(EventJson.parse("\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u00e9\\ud83d\\ude00\""))
            .isEqualTo("\"\\/\b\f\n\r\t\u00e9\uD83D\uDE00");
    }

    @Test
    void readsAStringAtAPath() {
        Object event = EventJson.parse("{\"a\": {\"b\": {\"c\": \"x\", \"n\": 1}, \"l\": [\"y\"]}}");

        assertThat(EventJson.string(event, "a", "b", "c")).isEqualTo("x");
        assertThat(EventJson.string(event, "a", "b", "n")).isEqualTo("1");
        assertThat(EventJson.string(event, "a", "l", "c")).isNull();
        assertThat(EventJson.string(event, "a", "missing", "c")).isNull();
        assertThat(EventJson.string(event, "a", "b")).isNull();
    }

    @Test
    void rejectsInvalidDocuments() {
        Map<String, String> invalid = Map.of(
            "", "Invalid JSON at offset 0: unexpected end",
            "{\"a\" 1}", "Invalid JSON at offset 5: expected ':'",
            "{\"a\": 1", "Invalid JSON at offset 7: expected '}'",
            "{a: 1}", "Invalid JSON at offset 2: expected a string",
            "[1 2]", "Invalid JSON at offset 3: expected ']'",
            "\"abc", "Invalid JSON at offset 4: unexpected end",
            "\"\\u12\"", "Invalid JSON at offset 3: unexpected end",
            "]", "Invalid JSON at offset 0: unexpected character ']'",
            "{} x", "Invalid JSON at offset 3: unexpected content");
        invalid.forEach((text, message) -> assertThatThrownBy(() -> EventJson.parse(text))
            .as(text).isInstanceOf(IllegalArgumentException.class).hasMessage(message));
        assertThatThrownBy(() -> EventJson.parse("\"\\uzzzz\"")).isInstanceOf(NumberFormatException.class);
    }
}
