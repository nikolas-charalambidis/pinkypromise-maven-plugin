/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.compare.Versions;
import dev.nichar.pinkypromise.contract.Kind;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An accepted contract change, configured as {@code <ignore>} in {@code <ignores>}. An ignored change is still
 * reported, with its justification, but does not count for the needed level. With {@code until}, the ignore counts
 * only while the baseline is older than that version, so it cannot hide a later change of the same attribute.
 *
 * <pre>
 * &lt;ignore&gt;
 *     &lt;subject&gt;scan.threads&lt;/subject&gt;
 *     &lt;key&gt;default&lt;/key&gt;
 *     &lt;justification&gt;The old default overloaded CI runners (#123).&lt;/justification&gt;
 *     &lt;until&gt;2.0.0&lt;/until&gt;
 * &lt;/ignore&gt;
 * </pre>
 */
public class Ignore {

    /**
     * The changed entry: {@code plugin}, a goal ({@code scan}), a parameter ({@code scan.threads}), or a line of an
     * extra section as {@code <section> <name>} ({@code pattern AWS Access Key}). {@code *} matches any run of
     * characters, e.g. {@code report.*} or {@code pattern AWS *}.
     */
    private String subject;

    /** The changed attribute, e.g. {@code default}; empty or {@code *} for any change, including removal. */
    private String key;

    /** Why the change is accepted. Mandatory. */
    private String justification;

    /**
     * The first baseline version the ignore no longer counts against, e.g. the release that made the change; empty for
     * no end.
     */
    private String until;

    /**
     * Creates an empty ignore, for the Maven configuration.
     */
    public Ignore() {
        // Filled by the Maven configurator.
    }

    /**
     * Creates an ignore.
     *
     * @param subject the changed entry
     * @param key the changed attribute, or {@code null} for any
     * @param justification why the change is accepted
     */
    public Ignore(String subject, String key, String justification) {
        this.subject = subject;
        this.key = key;
        this.justification = justification;
    }

    /**
     * Creates an ignore that expires.
     *
     * @param subject the changed entry
     * @param key the changed attribute, or {@code null} for any
     * @param justification why the change is accepted
     * @param until the first baseline version the ignore no longer counts against, or {@code null} for no end
     */
    public Ignore(String subject, String key, String justification, String until) {
        this(subject, key, justification);
        this.until = until;
    }

    /**
     * Returns the subject.
     *
     * @return the changed entry pattern
     */
    public String getSubject() {
        return subject;
    }

    /**
     * Returns the key.
     *
     * @return the changed attribute, or {@code null}
     */
    public String getKey() {
        return key;
    }

    /**
     * Returns the justification.
     *
     * @return why the change is accepted
     */
    public String getJustification() {
        return justification;
    }

    /**
     * Returns the version the ignore expires with.
     *
     * @return the first baseline version the ignore no longer counts against, or {@code null}
     */
    public String getUntil() {
        return until;
    }

    /**
     * Tells whether this ignore no longer counts against a baseline: the baseline is {@code until} or newer.
     *
     * @param baselineVersion the baseline version, or {@code null} when unknown (a local baseline file)
     * @return {@code true} when expired; never for an unknown baseline version or without {@code until}
     */
    public boolean expired(String baselineVersion) {
        return !isBlank(until) && !isBlank(baselineVersion) && Versions.compare(baselineVersion, until) >= 0;
    }

    /**
     * Checks that the subject and the justification are set, and that {@code until} is a version.
     *
     * @throws IllegalArgumentException when one is missing or invalid
     */
    public void validate() {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("An <ignore> needs a <subject>");
        }
        if (justification == null || justification.isBlank()) {
            throw new IllegalArgumentException(
                "The <ignore> of '" + subject + "' needs a <justification>: say why the change is accepted");
        }
        if (!isBlank(until) && !Character.isDigit(until.strip().charAt(0))) {
            throw new IllegalArgumentException(
                "The <until> of the <ignore> of '" + subject + "' is not a version: " + until.strip());
        }
    }

    /**
     * Tells whether this ignore accepts a change.
     *
     * @param kind the kind of the changed entry, e.g. {@link Kind#PARAM}
     * @param name the name of the changed entry, e.g. {@code scan.threads}
     * @param changedKey the changed attribute, or {@code null} for an added or removed entry
     * @return {@code true} when it matches
     */
    public boolean matches(Kind kind, String name, String changedKey) {
        boolean subjectMatches = kind.section()
            ? glob(subject).matcher(kind.keyword() + " " + name).matches()
            : glob(subject).matcher(name).matches() || Kind.PLUGIN.equals(kind) && "plugin".equals(subject.strip());
        boolean anyKey = key == null || key.isBlank() || "*".equals(key.strip());
        return subjectMatches && (anyKey || key.strip().equals(changedKey));
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static Pattern glob(String pattern) {
        StringBuilder regex = new StringBuilder();
        for (String part : pattern.strip().split("\\*", -1)) {
            if (!regex.isEmpty()) {
                regex.append(".*");
            }
            regex.append(Pattern.quote(part));
        }
        return Pattern.compile(regex.toString());
    }

    @Override
    public String toString() {
        return subject + (isBlank(key) ? "" : "#" + key) + (isBlank(until) ? "" : " until " + until) + ": "
            + justification;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Ignore other && Objects.equals(subject, other.subject) && Objects.equals(key, other.key)
            && Objects.equals(justification, other.justification) && Objects.equals(until, other.until);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subject, key, justification, until);
    }
}
