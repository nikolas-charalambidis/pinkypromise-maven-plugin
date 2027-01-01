/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import dev.nichar.pinkypromise.compare.Level;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Derives the baseline and the allowed level of a change from the branch it goes into: the first rule whose branch
 * matches the base branch wins. A rule with {@code skip} skips the check instead.
 *
 * <p>
 * Without configured rules, the defaults apply: {@code release/{X}.{Y}.x} gives {@code [{X}.{Y},{X}.{Y+1})} and
 * {@code patch}; any other branch {@code [0,)} and {@code minor}, or {@code major} with a milestone {@code X.0.0}.
 * </p>
 */
public final class BranchRules {

    /** The rules when none are configured. */
    public static final List<BranchRule> DEFAULTS = List.of(
        new BranchRule("release/{X}.{Y}.x", "[{X}.{Y},{X}.{Y+1})", "patch", null),
        new BranchRule("*", "[0,)", "minor", "\\d+\\.0\\.0"));

    /** A placeholder of a branch or a baseline, e.g. {@code {X}} or {@code {Z+1}}, or a {@code *} of a branch. */
    private static final Pattern PART = Pattern.compile("\\{[^}]*}|\\*");

    /** The placeholders of a baseline, with the captured number they need. */
    private static final Pattern BASELINE_PLACEHOLDER = Pattern.compile("\\{([XYZ])(\\+1)?}");

    /** The rules, compiled, in order. */
    private final List<Compiled> rules = new ArrayList<>();

    /**
     * Compiles the rules.
     *
     * @param rules the configured rules, or none for the {@link #DEFAULTS}
     * @throws IllegalArgumentException when a rule is invalid; the message names it
     */
    public BranchRules(List<BranchRule> rules) {
        List<BranchRule> effective = rules == null || rules.isEmpty() ? DEFAULTS : rules;
        for (int i = 0; i < effective.size(); i++) {
            this.rules.add(compile(effective.get(i), i + 1));
        }
    }

    private static Compiled compile(BranchRule rule, int position) {
        if (isBlank(rule.getBranch())) {
            throw new IllegalArgumentException("<branchRule> " + position + " needs a <branch>");
        }
        String name = "The <branchRule> of the branch '" + rule.getBranch() + "'";
        Set<String> captured = new HashSet<>();
        Pattern branch = branchPattern(rule.getBranch(), name, captured);
        if (rule.isSkip()) {
            return skipping(rule, name, branch);
        }
        if (isBlank(rule.getBaseline())) {
            throw new IllegalArgumentException(name + " needs a <baseline>, e.g. [0,) or [{X}.{Y},{X}.{Y+1})");
        }
        Matcher part = PART.matcher(rule.getBaseline());
        while (part.find()) {
            Matcher placeholder = BASELINE_PLACEHOLDER.matcher(part.group());
            if (!placeholder.matches()) {
                throw new IllegalArgumentException(name + " has the unknown placeholder " + part.group()
                    + " in its <baseline>; use {X}, {Y}, {Z}, {X+1}, {Y+1} or {Z+1}");
            }
            if (!captured.contains(placeholder.group(1))) {
                throw new IllegalArgumentException(name + " uses " + part.group() + " in its <baseline>, but its "
                    + "<branch> has no {" + placeholder.group(1) + "}");
            }
        }
        if (isBlank(rule.getAllowedLevel())) {
            throw new IllegalArgumentException(name + " needs an <allowedLevel>: patch, minor or major");
        }
        Level level;
        try {
            level = Level.parse(rule.getAllowedLevel());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
        }
        Pattern majorMilestone = null;
        if (!isBlank(rule.getMajorMilestone())) {
            try {
                majorMilestone = Pattern.compile(rule.getMajorMilestone().strip());
            } catch (PatternSyntaxException e) {
                throw new IllegalArgumentException(name + " has an invalid <majorMilestone>: " + e.getDescription(),
                    e);
            }
        }
        return new Compiled(rule, branch, level, majorMilestone);
    }

    /** Compiles a rule that skips the check: it has nothing but its branch. */
    private static Compiled skipping(BranchRule rule, String name, Pattern branch) {
        String element = !isBlank(rule.getBaseline()) ? "a <baseline>"
            : !isBlank(rule.getAllowedLevel()) ? "an <allowedLevel>"
                : !isBlank(rule.getMajorMilestone()) ? "a <majorMilestone>" : null;
        if (element != null) {
            throw new IllegalArgumentException(name + " has <skip>, so it cannot have " + element);
        }
        return new Compiled(rule, branch, null, null);
    }

    /**
     * Compiles a branch: {@code {X}}, {@code {Y}} and {@code {Z}} capture digits, {@code *} matches any characters, the
     * rest is
     * literal.
     */
    private static Pattern branchPattern(String branch, String name, Set<String> captured) {
        StringBuilder regex = new StringBuilder();
        Matcher part = PART.matcher(branch.strip());
        int literal = 0;
        while (part.find()) {
            regex.append(Pattern.quote(branch.strip().substring(literal, part.start())));
            literal = part.end();
            String text = part.group();
            if ("*".equals(text)) {
                regex.append(".*");
            } else if ("{X}".equals(text) || "{Y}".equals(text) || "{Z}".equals(text)) {
                String group = text.substring(1, 2);
                if (!captured.add(group)) {
                    throw new IllegalArgumentException(name + " has " + text + " more than once");
                }
                regex.append("(?<").append(group).append(">\\d+)");
            } else {
                throw new IllegalArgumentException(name + " has the unknown placeholder " + text
                    + " in its <branch>; use {X}, {Y} or {Z}");
            }
        }
        regex.append(Pattern.quote(branch.strip().substring(literal)));
        return Pattern.compile(regex.toString());
    }

    /**
     * Derives the baseline and the allowed level from the first rule that matches the base branch.
     *
     * @param inputs the base branch and the milestone
     * @return what was derived, possibly nothing
     */
    public Derivation derive(Inputs inputs) {
        if (inputs.baseBranch() == null) {
            return Derivation.none(inputs.baseBranchSource() + ", nothing derived.");
        }
        String base = "base branch " + inputs.baseBranch() + " (" + inputs.baseBranchSource() + ")";
        for (Compiled rule : rules) {
            Matcher branch = rule.branch.matcher(inputs.baseBranch());
            if (!branch.matches()) {
                continue;
            }
            if (rule.rule.isSkip()) {
                return Derivation.skip("the branch rule '" + rule.rule.getBranch().strip() + "' matches the "
                    + base);
            }
            String baseline = baseline(rule.rule.getBaseline().strip(), branch);
            Level level = rule.level;
            String milestone = "";
            if (rule.majorMilestone != null && Level.MAJOR.exceeds(level)) {
                String title = inputs.milestone().get();
                if (!isBlank(title)) {
                    milestone = ", milestone " + title.strip() + " (" + inputs.milestoneSource() + ")";
                    if (rule.majorMilestone.matcher(title.strip()).matches()) {
                        level = Level.MAJOR;
                    }
                }
            }
            return new Derivation(baseline, level, false, base + " matches the rule " + rule.rule.getBranch().strip()
                + milestone + ": baseline " + baseline + ", allowed level " + level.label() + ".");
        }
        return Derivation.none(base + " matches no rule, nothing derived.");
    }

    private static String baseline(String template, Matcher branch) {
        Matcher placeholder = BASELINE_PLACEHOLDER.matcher(template);
        StringBuilder baseline = new StringBuilder();
        while (placeholder.find()) {
            BigInteger number = new BigInteger(branch.group(placeholder.group(1)));
            if (placeholder.group(2) != null) {
                number = number.add(BigInteger.ONE);
            }
            placeholder.appendReplacement(baseline, number.toString());
        }
        placeholder.appendTail(baseline);
        return baseline.toString();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /**
     * A compiled rule.
     *
     * @param rule the configured rule
     * @param branch the branch pattern, with the groups {@code X}, {@code Y} and {@code Z} when captured
     * @param level the allowed level, or {@code null} when the rule skips the check
     * @param majorMilestone the milestone that allows {@code major}, or {@code null}
     */
    private record Compiled(BranchRule rule, Pattern branch, Level level, Pattern majorMilestone) {
    }

    /**
     * What the branch rules derived.
     *
     * @param baselineVersion the baseline version or range, or {@code null} when nothing was derived
     * @param allowedLevel the allowed level, or {@code null} when nothing was derived
     * @param skip whether the matching rule skips the check
     * @param reason the base branch, the milestone and the rule, or why nothing was derived
     */
    public record Derivation(String baselineVersion, Level allowedLevel, boolean skip, String reason) {

        private static Derivation none(String reason) {
            return new Derivation(null, null, false, reason);
        }

        private static Derivation skip(String reason) {
            return new Derivation(null, null, true, reason);
        }

        /**
         * Tells whether a rule matched.
         *
         * @return {@code false} when nothing was derived
         */
        public boolean derived() {
            return baselineVersion != null;
        }

        /**
         * Returns the log line of the derivation.
         *
         * @return e.g. {@code Branch rules: base branch master (GITHUB_BASE_REF) matches the rule *: baseline [0,),
         * allowed level minor.}, or {@code Skipped: the branch rule 'dependabot/*' matches the base branch
         * dependabot/maven/foo (GITHUB_BASE_REF).} when the rule skips the check
         */
        public String summary() {
            return skip ? "Skipped: " + reason + "." : Inputs.PREFIX + reason;
        }
    }
}
