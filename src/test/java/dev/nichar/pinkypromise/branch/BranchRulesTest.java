/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.branch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.branch.BranchRules.Derivation;
import dev.nichar.pinkypromise.compare.Level;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BranchRulesTest {

    /** How often the milestone was read. */
    private final AtomicInteger milestoneReads = new AtomicInteger();

    private Inputs inputs(String baseBranch, String milestone) {
        return new Inputs(baseBranch, "test", null, null, () -> {
            milestoneReads.incrementAndGet();
            return milestone;
        }, "the milestone source");
    }

    private static Derivation derive(List<BranchRule> rules, String baseBranch) {
        return new BranchRules(rules).derive(Inputs.of(baseBranch, "pinkypromise.baseBranch"));
    }

    private static BranchRule rule(String branch, String baseline) {
        return new BranchRule(branch, baseline, "patch", null);
    }

    private static BranchRule skipping(String branch) {
        BranchRule rule = new BranchRule(branch, null, null, null);
        rule.setSkip(true);
        return rule;
    }

    @Test
    void skipRuleSkipsTheCheck() {
        List<BranchRule> rules = List.of(skipping(" dependabot/* "), new BranchRule("*", "[0,)", "minor", ".*"));

        Derivation derivation = new BranchRules(rules).derive(inputs("dependabot/maven/foo", "2.0.0"));

        assertThat(derivation.skip()).isTrue();
        assertThat(derivation.derived()).isFalse();
        assertThat(derivation.baselineVersion()).isNull();
        assertThat(derivation.allowedLevel()).isNull();
        assertThat(derivation.summary()).isEqualTo(
            "Skipped: the branch rule 'dependabot/*' matches the base branch dependabot/maven/foo (test).");
        assertThat(milestoneReads).hasValue(0);
    }

    @Test
    void skipRuleAppliesOnlyWhenItIsTheFirstMatch() {
        List<BranchRule> rules = List.of(rule("docs/{X}.x", "[{X},{X+1})"), skipping("docs/*"),
            new BranchRule("*", "[0,)", "minor", null));

        assertThat(derive(rules, "docs/1.x").skip()).isFalse();
        assertThat(derive(rules, "docs/1.x").baselineVersion()).isEqualTo("[1,2)");
        assertThat(derive(rules, "docs/readme").skip()).isTrue();
        assertThat(derive(rules, "master").skip()).isFalse();
        assertThat(derive(rules, "master").baselineVersion()).isEqualTo("[0,)");
    }

    @Test
    void skipRuleHasOnlyABranch() {
        BranchRule baseline = new BranchRule("docs/*", "[0,)", null, null);
        baseline.setSkip(true);
        assertInvalid(baseline, "The <branchRule> of the branch 'docs/*' has <skip>, so it cannot have a <baseline>");
        BranchRule level = new BranchRule("docs/*", " ", "minor", null);
        level.setSkip(true);
        assertInvalid(level, "The <branchRule> of the branch 'docs/*' has <skip>, so it cannot have an "
            + "<allowedLevel>");
        BranchRule milestone = new BranchRule("docs/*", null, null, ".*");
        milestone.setSkip(true);
        assertInvalid(milestone, "The <branchRule> of the branch 'docs/*' has <skip>, so it cannot have a "
            + "<majorMilestone>");
        assertInvalid(skipping(null), "<branchRule> 1 needs a <branch>");
        assertInvalid(skipping("{W}/*"), "The <branchRule> of the branch '{W}/*' has the unknown placeholder {W} in "
            + "its <branch>; use {X}, {Y} or {Z}");
    }

    @Test
    void defaultReleaseBranchAllowsPatchOfItsLine() {
        Derivation derivation = new BranchRules(List.of()).derive(inputs("release/1.1.x", "3.0.0"));

        assertThat(derivation.derived()).isTrue();
        assertThat(derivation.baselineVersion()).isEqualTo("[1.1,1.2)");
        assertThat(derivation.allowedLevel()).isEqualTo(Level.PATCH);
        assertThat(derivation.summary()).isEqualTo("Branch rules: base branch release/1.1.x (test) matches the rule "
            + "release/{X}.{Y}.x: baseline [1.1,1.2), allowed level patch.");
        // The release rule has no majorMilestone, so the milestone is never read.
        assertThat(milestoneReads).hasValue(0);
    }

    @Test
    void defaultRulesAllowMinorOnAnyOtherBranch() {
        for (String branch : List.of("master", "main", "feature/branch-rules", "release/1a1.x", "release/1.x")) {
            Derivation derivation = new BranchRules(null).derive(inputs(branch, null));

            assertThat(derivation.baselineVersion()).as(branch).isEqualTo("[0,)");
            assertThat(derivation.allowedLevel()).as(branch).isEqualTo(Level.MINOR);
            assertThat(derivation.summary()).as(branch).endsWith(" (test) matches the rule *: baseline [0,), allowed "
                + "level minor.");
        }
    }

    @Test
    void defaultRulesAllowMajorWithAMajorMilestone() {
        Derivation derivation = new BranchRules(List.of()).derive(inputs("master", " 2.0.0 "));

        assertThat(derivation.allowedLevel()).isEqualTo(Level.MAJOR);
        assertThat(derivation.summary()).isEqualTo("Branch rules: base branch master (test) matches the rule *, "
            + "milestone 2.0.0 (the milestone source) matching \\d+\\.0\\.0: baseline [0,), allowed level major.");
        assertThat(milestoneReads).hasValue(1);
    }

    @Test
    void otherMilestoneKeepsTheLevel() {
        Derivation derivation = new BranchRules(List.of()).derive(inputs("master", "1.3.0"));

        assertThat(derivation.allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(derivation.summary()).contains(", milestone 1.3.0 (the milestone source): ");
    }

    @Test
    void blankMilestoneIsNotLogged() {
        assertThat(new BranchRules(List.of()).derive(inputs("master", " ")).summary()).doesNotContain("milestone");
    }

    @Test
    void majorRuleNeverReadsTheMilestone() {
        BranchRule next = new BranchRule("next", "[0,)", "major", ".*");

        assertThat(new BranchRules(List.of(next)).derive(inputs("next", "2.0.0")).allowedLevel())
            .isEqualTo(Level.MAJOR);
        assertThat(milestoneReads).hasValue(0);
    }

    private static BranchRule withMilestones(BranchRule rule, MilestoneRule... milestones) {
        rule.getMilestones().addAll(List.of(milestones));
        return rule;
    }

    @Test
    void milestoneRaisesTheLevel() {
        BranchRules rules = new BranchRules(List.of(withMilestones(rule("release/{X}.{Y}.x", "[{X}.{Y},{X}.{Y+1})"),
            new MilestoneRule(" \\d+\\.\\d+\\.0 ", "minor"))));

        Derivation minor = rules.derive(inputs("release/1.2.x", "1.3.0"));
        assertThat(minor.allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(minor.summary()).isEqualTo("Branch rules: base branch release/1.2.x (test) matches the rule "
            + "release/{X}.{Y}.x, milestone 1.3.0 (the milestone source) matching \\d+\\.\\d+\\.0: baseline [1.2,1.3), "
            + "allowed level minor.");

        Derivation patch = rules.derive(inputs("release/1.2.x", "1.2.5"));
        assertThat(patch.allowedLevel()).isEqualTo(Level.PATCH);
        assertThat(patch.summary()).isEqualTo("Branch rules: base branch release/1.2.x (test) matches the rule "
            + "release/{X}.{Y}.x, milestone 1.2.5 (the milestone source): baseline [1.2,1.3), allowed level patch.");
    }

    @Test
    void highestMatchingMilestoneApplies() {
        BranchRules rules = new BranchRules(List.of(withMilestones(new BranchRule("*", "[0,)", "patch", null),
            new MilestoneRule("\\d+\\.\\d+\\.\\d+", "minor"), new MilestoneRule("\\d+\\.0\\.0", "major"))));

        Derivation major = rules.derive(inputs("master", "2.0.0"));
        assertThat(major.allowedLevel()).isEqualTo(Level.MAJOR);
        assertThat(major.summary()).contains("milestone 2.0.0 (the milestone source) matching \\d+\\.0\\.0: ");
        Derivation minor = rules.derive(inputs("master", "1.1.0"));
        assertThat(minor.allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(minor.summary()).contains("milestone 1.1.0 (the milestone source) matching \\d+\\.\\d+\\.\\d+: ");
        assertThat(rules.derive(inputs("master", "next")).allowedLevel()).isEqualTo(Level.PATCH);
    }

    @Test
    void majorMilestoneAppliesAfterABroaderEntry() {
        BranchRules rules = new BranchRules(List.of(withMilestones(new BranchRule("*", "[0,)", "patch", "\\d+\\.0\\.0"),
            new MilestoneRule("\\d+\\.\\d+\\.0", "minor"))));

        Derivation derivation = rules.derive(inputs("master", "2.0.0"));

        assertThat(derivation.allowedLevel()).isEqualTo(Level.MAJOR);
        assertThat(derivation.summary()).contains(" matching \\d+\\.0\\.0: ");
        assertThat(rules.derive(inputs("master", "2.1.0")).allowedLevel()).isEqualTo(Level.MINOR);
    }

    @Test
    void firstOfTheHighestMatchingMilestonesIsLogged() {
        BranchRules rules = new BranchRules(List.of(withMilestones(new BranchRule("*", "[0,)", "patch", "\\d+\\.0\\.0"),
            new MilestoneRule("\\d+\\.\\d+\\.0", "minor"), new MilestoneRule("2\\..*", "major"))));

        assertThat(rules.derive(inputs("master", "2.0.0")).summary()).contains(" matching 2\\..*: ");
    }

    @Test
    void milestoneNeverLowersTheLevel() {
        BranchRules rules = new BranchRules(List.of(withMilestones(new BranchRule("*", "[0,)", "minor", "3\\.0\\.0"),
            new MilestoneRule(".*", "patch"))));

        Derivation derivation = rules.derive(inputs("master", "2.0.0"));

        assertThat(derivation.allowedLevel()).isEqualTo(Level.MINOR);
        assertThat(derivation.summary()).endsWith("milestone 2.0.0 (the milestone source): baseline [0,), allowed "
            + "level minor.");
    }

    @Test
    void milestoneIsNotReadWhenNoEntryRaisesTheLevel() {
        BranchRules rules = new BranchRules(List.of(withMilestones(new BranchRule("*", "[0,)", "minor", null),
            new MilestoneRule(".*", "patch"), new MilestoneRule(".*", "minor"))));

        assertThat(rules.derive(inputs("master", "2.0.0")).summary()).doesNotContain("milestone");
        assertThat(milestoneReads).hasValue(0);
    }

    @Test
    void invalidMilestonesAreErrorsNamingTheRuleAndTheEntry() {
        String dev = "The <branchRule> of the branch 'dev'";
        assertInvalid(withMilestones(rule("dev", "[0,)"), new MilestoneRule(".*", "minor"), new MilestoneRule(" ",
            "minor")), dev + " needs a <pattern> in its <milestone> 2");
        assertInvalid(withMilestones(rule("dev", "[0,)"), new MilestoneRule(".*", null)),
            dev + " needs an <allowedLevel> in its <milestone> 1: patch, minor or major");
        assertInvalid(withMilestones(rule("dev", "[0,)"), new MilestoneRule(".*", "huge")),
            dev + ", <milestone> 1: Unknown level 'huge'; use patch, minor or major");
        assertInvalid(withMilestones(rule("dev", "[0,)"), new MilestoneRule("(2", "major")),
            dev + " has an invalid <pattern> in its <milestone> 1: Unclosed group");
        assertInvalid(withMilestones(skipping("dev"), new MilestoneRule(".*", "major")),
            dev + " has <skip>, so it cannot have <milestones>");
    }

    private static BranchRule fromSource(BranchRule rule, String sourceBranch) {
        rule.setSourceBranch(sourceBranch);
        return rule;
    }

    private static Inputs withSource(String baseBranch, String sourceBranch) {
        return Inputs.of(baseBranch, "GITHUB_BASE_REF").withSourceBranch(sourceBranch, "GITHUB_HEAD_REF");
    }

    @Test
    void sourceBranchRuleSkipsPullRequestsFromMatchingBranches() {
        BranchRules rules = new BranchRules(List.of(fromSource(skipping("*"), " dependabot/* "), new BranchRule("*",
            "[0,)", "minor", null)));

        Derivation skip = rules.derive(withSource("master", "dependabot/maven/foo"));
        assertThat(skip.skip()).isTrue();
        assertThat(skip.summary()).isEqualTo("Skipped: the branch rule '* from dependabot/*' matches the base branch "
            + "master (GITHUB_BASE_REF) with source branch dependabot/maven/foo (GITHUB_HEAD_REF).");

        Derivation other = rules.derive(withSource("master", "feature/dependabot/x"));
        assertThat(other.skip()).isFalse();
        assertThat(other.summary()).isEqualTo("Branch rules: base branch master (GITHUB_BASE_REF) matches the rule *: "
            + "baseline [0,), allowed level minor.");
    }

    @Test
    void sourceBranchRuleNeedsAKnownSourceBranch() {
        BranchRules rules = new BranchRules(List.of(fromSource(skipping("*"), "*"), new BranchRule("master", "[0,)",
            "minor", null)));

        assertThat(rules.derive(Inputs.of("master", "GITHUB_REF_NAME")).skip()).isFalse();
        assertThat(rules.derive(withSource("master", "anything")).skip()).isTrue();
    }

    @Test
    void sourceBranchRuleMatchesTheBaseBranchToo() {
        BranchRules rules = new BranchRules(List.of(fromSource(rule("release/{X}.{Y}.x", "[{X}.{Y},{X}.{Y+1})"),
            "hotfix/*"), new BranchRule("*", "[0,)", "minor", null)));

        Derivation hotfix = rules.derive(withSource("release/1.2.x", "hotfix/foo"));
        assertThat(hotfix.baselineVersion()).isEqualTo("[1.2,1.3)");
        assertThat(hotfix.summary()).isEqualTo("Branch rules: base branch release/1.2.x (GITHUB_BASE_REF) with source "
            + "branch hotfix/foo (GITHUB_HEAD_REF) matches the rule release/{X}.{Y}.x from hotfix/*: baseline "
            + "[1.2,1.3), allowed level patch.");
        assertThat(rules.derive(withSource("master", "hotfix/foo")).baselineVersion()).isEqualTo("[0,)");
        assertThat(rules.derive(withSource("release/1.2.x", "feature/foo")).allowedLevel()).isEqualTo(Level.MINOR);
    }

    @Test
    void invalidSourceBranchesAreErrors() {
        assertInvalid(fromSource(skipping("*"), "release/{X}.x"), "The <branchRule> of the branch '*' has the "
            + "placeholder {X} in its <sourceBranch>; only * is allowed there");
        assertInvalid(fromSource(rule("*", "[0,)"), " "), "The <branchRule> of the branch '*' has an empty "
            + "<sourceBranch>");
    }

    @Test
    void sourceBranchIsPartOfTheRule() {
        BranchRule rule = fromSource(skipping("*"), "dependabot/*");

        assertThat(rule).hasToString("* from dependabot/*: skip").isNotEqualTo(skipping("*"))
            .hasSameHashCodeAs(fromSource(skipping("*"), "dependabot/*"));
        assertThat(fromSource(rule("*", "[0,)"), "x")).hasToString("* from x: [0,), patch");
    }

    @Test
    void defaultsAreTheDocumentedRules() {
        assertThat(BranchRules.DEFAULTS).containsExactly(
            new BranchRule("release/{X}.{Y}.x", "[{X}.{Y},{X}.{Y+1})", "patch", null),
            new BranchRule("*", "[0,)", "minor", "\\d+\\.0\\.0"));
    }

    @Test
    void firstMatchingRuleWins() {
        List<BranchRule> rules = List.of(rule("support/{X}.x", "[{X},{X+1})"), rule("support/*", "[0,)"),
            new BranchRule("*", "1.0.0", "minor", null));

        assertThat(derive(rules, "support/1.x").baselineVersion()).isEqualTo("[1,2)");
        assertThat(derive(rules, "support/legacy").baselineVersion()).isEqualTo("[0,)");
        assertThat(derive(rules, "develop").baselineVersion()).isEqualTo("1.0.0");
        assertThat(derive(rules, "develop").allowedLevel()).isEqualTo(Level.MINOR);
    }

    @Test
    void templatesAddOneToTheCapturedNumbers() {
        List<BranchRule> rules = List.of(rule("v{X}.{Y}", "[{X}.{Y},{X+1}.0) {Y+1}"));

        // Leading zeros are dropped, and a large number does not overflow.
        assertThat(derive(rules, "v09.99999999999999999999").baselineVersion())
            .isEqualTo("[9.99999999999999999999,10.0) 100000000000000000000");
    }

    @Test
    void zCapturesThePatchNumber() {
        List<BranchRule> rules = List.of(rule("hotfix/{X}.{Y}.{Z}", "{X}.{Y}.{Z}"), rule("next/{Z}", "[{Z},{Z+1})"));

        assertThat(derive(rules, "hotfix/1.2.3").baselineVersion()).isEqualTo("1.2.3");
        assertThat(derive(rules, "hotfix/1.2.x").derived()).isFalse();
        assertThat(derive(rules, "next/09").baselineVersion()).isEqualTo("[9,10)");
    }

    @Test
    void capturedNumbersAreDigits() {
        List<BranchRule> rules = List.of(rule("release/{X}.{Y}.x", "[{X}.{Y},)"));

        assertThat(derive(rules, "release/1.x.x").derived()).isFalse();
        assertThat(derive(rules, "release/-1.0.x").derived()).isFalse();
        assertThat(derive(rules, "release/.0.x").derived()).isFalse();
    }

    @Test
    void starMatchesAnyCharactersIncludingSlashes() {
        List<BranchRule> rules = List.of(rule("feature/*/x", "[0,)"));

        assertThat(derive(rules, "feature/a/b/x").derived()).isTrue();
        assertThat(derive(rules, "feature//x").derived()).isTrue();
        assertThat(derive(rules, "feature/a/y").derived()).isFalse();
    }

    @Test
    void otherCharactersAreLiteral() {
        List<BranchRule> rules = List.of(rule("release-(1.0)+", "[0,)"));

        assertThat(derive(rules, "release-(1.0)+").derived()).isTrue();
        assertThat(derive(rules, "release-(1x0)+").derived()).isFalse();
        assertThat(derive(rules, "release-1.0").derived()).isFalse();
    }

    @Test
    void noMatchingRuleDerivesNothing() {
        Derivation derivation = derive(List.of(rule("develop", "[0,)")), "main");

        assertThat(derivation.derived()).isFalse();
        assertThat(derivation.baselineVersion()).isNull();
        assertThat(derivation.allowedLevel()).isNull();
        assertThat(derivation.summary()).isEqualTo(
            "Branch rules: base branch main (pinkypromise.baseBranch) matches no rule, nothing derived.");
    }

    @Test
    void noBaseBranchDerivesNothing() {
        Derivation derivation = new BranchRules(List.of()).derive(Inputs.none("GitHub push of the tag v1.0.0"));

        assertThat(derivation.derived()).isFalse();
        assertThat(derivation.summary()).isEqualTo("Branch rules: GitHub push of the tag v1.0.0, nothing derived.");
    }

    @Test
    void invalidRulesAreErrorsNamingTheRule() {
        assertInvalid(new BranchRule(null, "[0,)", "minor", null), "<branchRule> 1 needs a <branch>");
        assertInvalid(new BranchRule("dev", " ", "minor", null),
            "The <branchRule> of the branch 'dev' needs a <baseline>, e.g. [0,) or [{X}.{Y},{X}.{Y+1})");
        assertInvalid(new BranchRule("dev", "[0,)", null, null),
            "The <branchRule> of the branch 'dev' needs an <allowedLevel>: patch, minor or major");
        assertInvalid(new BranchRule("dev", "[0,)", "huge", null),
            "The <branchRule> of the branch 'dev': Unknown level 'huge'; use patch, minor or major");
        assertInvalid(new BranchRule("dev", "[0,)", "minor", "(2"), "The <branchRule> of the branch 'dev' has an "
            + "invalid <majorMilestone>: Unclosed group");
        assertInvalid(rule("{X}.{X}.x", "[0,)"), "The <branchRule> of the branch '{X}.{X}.x' has {X} more than once");
        assertInvalid(rule("{W}.x", "[0,)"),
            "The <branchRule> of the branch '{W}.x' has the unknown placeholder {W} in "
                + "its <branch>; use {X}, {Y} or {Z}");
        assertInvalid(rule("{X+1}.x", "[0,)"), "The <branchRule> of the branch '{X+1}.x' has the unknown placeholder "
            + "{X+1} in its <branch>; use {X}, {Y} or {Z}");
        assertInvalid(rule("{Z+1}.x", "[0,)"), "The <branchRule> of the branch '{Z+1}.x' has the unknown placeholder "
            + "{Z+1} in its <branch>; use {X}, {Y} or {Z}");
        assertInvalid(rule("{X}.x", "[{X}.{Y-1},)"), "The <branchRule> of the branch '{X}.x' has the unknown "
            + "placeholder {Y-1} in its <baseline>; use {X}, {Y}, {Z}, {X+1}, {Y+1} or {Z+1}");
        assertInvalid(rule("{X}.x", "[{X}.{W},)"), "The <branchRule> of the branch '{X}.x' has the unknown "
            + "placeholder {W} in its <baseline>; use {X}, {Y}, {Z}, {X+1}, {Y+1} or {Z+1}");
        assertInvalid(rule("{Z}.{Z}", "[0,)"), "The <branchRule> of the branch '{Z}.{Z}' has {Z} more than once");
        assertInvalid(rule("{X}.{Y}.x", "[{X}.{Y}.{Z},)"),
            "The <branchRule> of the branch '{X}.{Y}.x' uses {Z} in its <baseline>, but its <branch> has no {Z}");
        assertInvalid(rule("{X}.{Y}.x", "[{X}.{Y}.{Z+1},)"),
            "The <branchRule> of the branch '{X}.{Y}.x' uses {Z+1} in its <baseline>, but its <branch> has no {Z}");
        assertInvalid(rule("{Y}.x", "[{X+1},)"),
            "The <branchRule> of the branch '{Y}.x' uses {X+1} in its <baseline>, but its <branch> has no {X}");
    }

    @Test
    void invalidSecondRuleIsNamedByPosition() {
        assertThatThrownBy(() -> new BranchRules(List.of(rule("dev", "[0,)"), new BranchRule(" ", "[0,)", "minor",
            null)))).isInstanceOf(IllegalArgumentException.class).hasMessage("<branchRule> 2 needs a <branch>");
    }

    private static void assertInvalid(BranchRule rule, String message) {
        assertThatThrownBy(() -> new BranchRules(List.of(rule))).isInstanceOf(IllegalArgumentException.class)
            .hasMessage(message);
    }

    @Test
    void ruleDescribesItself() {
        assertThat(BranchRules.DEFAULTS.get(0)).hasToString("release/{X}.{Y}.x: [{X}.{Y},{X}.{Y+1})" + ", patch");
        assertThat(BranchRules.DEFAULTS.get(1)).hasToString("*: [0,), minor, major on milestone \\d+\\.0\\.0");
        assertThat(BranchRules.DEFAULTS.get(1)).hasSameHashCodeAs(new BranchRule("*", "[0,)", "minor",
            "\\d+\\.0\\.0")).isNotEqualTo(rule("*", "[0,)")).isNotEqualTo("*");
        assertThat(new BranchRule().getBranch()).isNull();
        assertThat(new BranchRule().isSkip()).isFalse();
        assertThat(new BranchRule().getMilestones()).isEmpty();
        assertThat(withMilestones(new BranchRule("*", "[0,)", "patch", "\\d+\\.0\\.0"), new MilestoneRule("1\\..*",
            "minor"))).hasToString("*: [0,), patch, minor on milestone 1\\..*, major on milestone \\d+\\.0\\.0")
                .isNotEqualTo(new BranchRule("*", "[0,)", "patch", "\\d+\\.0\\.0"));
        assertThat(new MilestoneRule("1\\..*", "minor")).isEqualTo(new MilestoneRule("1\\..*", "minor"))
            .hasSameHashCodeAs(new MilestoneRule("1\\..*", "minor")).isNotEqualTo(new MilestoneRule("1\\..*", "major"))
            .isNotEqualTo("1\\..*");
        assertThat(new MilestoneRule().getPattern()).isNull();
        assertThat(skipping("docs/*")).hasToString("docs/*: skip").isEqualTo(skipping("docs/*"))
            .hasSameHashCodeAs(skipping("docs/*")).isNotEqualTo(new BranchRule("docs/*", null, null, null));
    }
}
