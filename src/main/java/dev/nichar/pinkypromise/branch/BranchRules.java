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
 * matches the base branch wins. A rule with a {@code sourceBranch} also needs the source branch of a pull request to
 * match. A rule with {@code skip} skips the check instead.
 *
 * <p>
 * Without configured rules, the defaults apply: {@code release/{X}.{Y}.x} gives {@code [{X}.{Y},{X}.{Y+1})} and
 * {@code patch}; any other branch {@code [0,)} and {@code minor}, or {@code major} with a milestone {@code X.0.0}.
 * </p>
 *
 * <p>
 * The milestone is read only when a milestone rule of the matching rule could raise its level; every milestone rule
 * that matches the whole milestone applies, so the allowed level is the highest of the rule's level and theirs, in any
 * order.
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
        Pattern source = rule.getSourceBranch() == null ? null : sourcePattern(rule.getSourceBranch(), name);
        if (rule.isSkip()) {
            return skipping(rule, name, branch, source);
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
        return new Compiled(rule, branch, source, level, milestones(rule, name));
    }

    /** Compiles the milestones of a rule, the {@code majorMilestone} last. */
    private static List<Milestone> milestones(BranchRule rule, String name) {
        List<Milestone> milestones = new ArrayList<>();
        List<MilestoneRule> configured = rule.getMilestones();
        for (int i = 0; i < configured.size(); i++) {
            MilestoneRule milestone = configured.get(i);
            String entry = "<milestone> " + (i + 1);
            if (isBlank(milestone.getPattern())) {
                throw new IllegalArgumentException(name + " needs a <pattern> in its " + entry);
            }
            if (isBlank(milestone.getAllowedLevel())) {
                throw new IllegalArgumentException(name + " needs an <allowedLevel> in its " + entry
                    + ": patch, minor or major");
            }
            Level level;
            try {
                level = Level.parse(milestone.getAllowedLevel());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(name + ", " + entry + ": " + e.getMessage(), e);
            }
            milestones.add(new Milestone(compile(milestone.getPattern(), name + " has an invalid <pattern> in its "
                + entry), level));
        }
        if (!isBlank(rule.getMajorMilestone())) {
            milestones.add(new Milestone(compile(rule.getMajorMilestone(), name + " has an invalid <majorMilestone>"),
                Level.MAJOR));
        }
        return milestones;
    }

    private static Pattern compile(String regex, String invalid) {
        try {
            return Pattern.compile(regex.strip());
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException(invalid + ": " + e.getDescription(), e);
        }
    }

    /** Compiles a rule that skips the check: it has nothing but its branch. */
    private static Compiled skipping(BranchRule rule, String name, Pattern branch, Pattern source) {
        String element = !isBlank(rule.getBaseline()) ? "a <baseline>"
            : !isBlank(rule.getAllowedLevel()) ? "an <allowedLevel>"
                : !rule.getMilestones().isEmpty() ? "<milestones>"
                    : !isBlank(rule.getMajorMilestone()) ? "a <majorMilestone>" : null;
        if (element != null) {
            throw new IllegalArgumentException(name + " has <skip>, so it cannot have " + element);
        }
        return new Compiled(rule, branch, source, null, List.of());
    }

    /** Compiles a source branch: {@code *} matches any characters, the rest is literal; no placeholder. */
    private static Pattern sourcePattern(String sourceBranch, String name) {
        if (isBlank(sourceBranch)) {
            throw new IllegalArgumentException(name + " has an empty <sourceBranch>");
        }
        Matcher part = PART.matcher(sourceBranch);
        while (part.find()) {
            if (!"*".equals(part.group())) {
                throw new IllegalArgumentException(name + " has the placeholder " + part.group()
                    + " in its <sourceBranch>; only * is allowed there");
            }
        }
        return branchPattern(sourceBranch, name, new HashSet<>());
    }

    /**
     * Compiles a branch: {@code {X}}, {@code {Y}} and {@code {Z}} capture digits, {@code *} matches any characters, the
     * rest is literal.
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
        for (Compiled rule : rules) {
            Matcher branch = rule.branch.matcher(inputs.baseBranch());
            if (!branch.matches() || !sourceMatches(rule, inputs)) {
                continue;
            }
            String base = "base branch " + inputs.baseBranch() + " (" + inputs.baseBranchSource() + ")";
            String name = rule.rule.getBranch().strip();
            if (rule.source != null) {
                base += " with source branch " + inputs.sourceBranch() + " (" + inputs.sourceBranchSource() + ")";
                name += " from " + rule.rule.getSourceBranch().strip();
            }
            if (rule.rule.isSkip()) {
                return Derivation.skip("the branch rule '" + name + "' matches the " + base);
            }
            String baseline = baseline(rule.rule.getBaseline().strip(), branch);
            Level level = rule.level;
            StringBuilder milestone = new StringBuilder();
            Milestone raising = rule.milestones.stream().anyMatch(m -> m.level.exceeds(rule.level))
                ? raising(rule, inputs, milestone)
                : null;
            if (raising != null) {
                level = raising.level;
                milestone.append(" matching ").append(raising.pattern.pattern());
            }
            return new Derivation(baseline, level, false, base + " matches the rule " + name + milestone
                + ": baseline " + baseline + ", allowed level " + level.label() + ".");
        }
        return Derivation.none("base branch " + inputs.baseBranch() + " (" + inputs.baseBranchSource()
            + ") matches no rule, nothing derived.");
    }

    /** Tells whether a rule has no source branch, or the source branch is known and matches it. */
    private static boolean sourceMatches(Compiled rule, Inputs inputs) {
        return rule.source == null || inputs.sourceBranch() != null && rule.source.matcher(inputs.sourceBranch())
            .matches();
    }

    /**
     * Reads the milestone and returns the matching milestone rule with the highest level, the first of them on a tie,
     * when it raises the level.
     *
     * @param milestone receives the milestone and its source for the log
     */
    private static Milestone raising(Compiled rule, Inputs inputs, StringBuilder milestone) {
        String title = inputs.milestone().get();
        if (isBlank(title)) {
            return null;
        }
        milestone.append(", milestone ").append(title.strip()).append(" (").append(inputs.milestoneSource())
            .append(')');
        Milestone highest = null;
        for (Milestone candidate : rule.milestones) {
            Level floor = highest == null ? rule.level : highest.level;
            if (candidate.level.exceeds(floor) && candidate.pattern.matcher(title.strip()).matches()) {
                highest = candidate;
            }
        }
        return highest;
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
     * @param source the source branch pattern, or {@code null} when the rule has none
     * @param level the allowed level, or {@code null} when the rule skips the check
     * @param milestones the milestones that raise the level, the {@code majorMilestone} last
     */
    private record Compiled(BranchRule rule, Pattern branch, Pattern source, Level level, List<Milestone> milestones) {
    }

    /**
     * A compiled milestone rule.
     *
     * @param pattern the regular expression of the whole milestone
     * @param level the allowed level when it matches
     */
    private record Milestone(Pattern pattern, Level level) {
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
