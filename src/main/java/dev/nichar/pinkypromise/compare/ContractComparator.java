/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.compare;

import dev.nichar.pinkypromise.Ignore;
import dev.nichar.pinkypromise.contract.ClassReader;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import dev.nichar.pinkypromise.contract.Entry;
import dev.nichar.pinkypromise.contract.Kind;
import dev.nichar.pinkypromise.contract.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Compares two contracts and tells which SemVer level each difference needs.
 *
 * <p>
 * The rules, for a release that existing builds must keep working with:
 * </p>
 * <ul>
 * <li>A goal or an optional parameter added: minor. A required parameter without a default added: major.</li>
 * <li>A goal or parameter removed: major.</li>
 * <li>{@code -D} property, expression or default value added, removed or changed: major, except a property added
 * where there was none (minor).</li>
 * <li>Required: optional to required is major, required to optional minor.</li>
 * <li>Type: changes in {@link TypeCompatibility} are a patch, every other change is major.</li>
 * <li>Alias added: minor; removed or changed: major.</li>
 * <li>Enum constants ({@code values}): each constant removed is major, each constant added minor. Constants where
 * there were none (the type became an enum, or was not loadable before): minor; no constants any more: major.</li>
 * <li>A property of a parameter's type ({@code property} line) added: minor; removed (or renamed): major, as POMs
 * that set it fail. Its type and enum constants compare like those of a parameter. Its default (the initial value
 * in a bean created with its no-arg constructor) added, removed or changed: major, like a parameter default.</li>
 * <li>Deprecated: added is minor, removed is a patch.</li>
 * <li>Default phase or aggregator changed, goal prefix changed: major.</li>
 * <li>Requires a project: now required is major, no longer required minor.</li>
 * <li>Thread safety changed: minor (Maven only warns in parallel builds).</li>
 * <li>Dependency resolution or collection scope ({@code requiresDependencyResolution},
 * {@code requiresDependencyCollection}) widened or newly required: major; narrowed or dropped: minor. A scope is the
 * set of artifact scopes it includes, and scopes are ordered by inclusion of these sets: none &lt; {@code compile}
 * &lt; {@code compile+runtime} &lt; {@code test}, and none &lt; {@code runtime} &lt; {@code runtime+system} &lt;
 * {@code compile+runtime}. Scopes that do not include one another ({@code compile} and {@code runtime}, or
 * {@code compile} and {@code runtime+system}) and unknown scopes: major.</li>
 * <li>Requires being online: now required is major, no longer required minor.</li>
 * <li>Forked lifecycle ({@code executePhase}, {@code executeGoal}, {@code executeLifecycle}) added, removed or
 * changed: major.</li>
 * <li>Inherited by default changed: major.</li>
 * <li>Requires direct invocation: now required is major, no longer required minor.</li>
 * <li>Instantiation strategy changed: patch.</li>
 * <li>Minimum Java or Maven version raised or newly set: major; lowered or dropped: minor.</li>
 * <li>Any other attribute: major, to be on the safe side.</li>
 * <li>A line of an extra section ({@link Kind#section(String)}), identified by its section and name: added is minor,
 * removed is major, and any attribute added, removed or changed is major.</li>
 * </ul>
 * <p>
 * A kind of line or a key that only one of the contracts can carry ({@link Contract#schema()}) is not compared: a
 * baseline read from a plugin descriptor, or embedded by an older pinkypromise, cannot have the newer ones. They are
 * left out and listed once by {@link #notComparable(Contract, Contract)}, not reported as added or removed. So is an
 * extra section that only one of the contracts has, e.g. one the baseline was released without.
 * </p>
 */
public final class ContractComparator {

    /**
     * The artifact scopes each dependency resolution or collection scope includes, as Maven resolves them. A scope
     * that includes the artifact scopes of another is wider.
     */
    private static final Map<String, Set<String>> RESOLUTION_SCOPES = Map.of(
        "none", Set.of(),
        "compile", Set.of("compile", "system", "provided"),
        "compile+runtime", Set.of("compile", "system", "provided", "runtime"),
        "runtime", Set.of("compile", "runtime"),
        "runtime+system", Set.of("compile", "system", "runtime"),
        "test", Set.of("compile", "system", "provided", "runtime", "test"));

    private ContractComparator() {
    }

    /**
     * Compares the baseline contract with the current one.
     *
     * @param baseline the contract of the last release
     * @param current the contract being built
     * @param ignores accepted changes
     * @return the changes, in contract order, with ignores applied
     */
    public static List<Change> compare(Contract baseline, Contract current, List<Ignore> ignores) {
        Map<String, Entry> before = comparable(baseline, current.schema()).byId();
        Map<String, Entry> after = comparable(current, baseline.schema()).byId();
        Set<String> ids = new LinkedHashSet<>(before.keySet());
        ids.addAll(after.keySet());

        List<Change> changes = new ArrayList<>();
        for (String id : ids) {
            Entry old = before.get(id);
            Entry now = after.get(id);
            if (old == null) {
                changes.add(added(now));
            } else if (now == null) {
                changes.add(new Change(old.kind(), old.name(), null, ContractFormat.format(old), null, Level.MAJOR,
                    old.kind().section() ? "removed; users that rely on it break" : "removed; builds that use it fail",
                    null));
            } else {
                compareAttributes(old, now, changes);
            }
        }

        List<Change> result = new ArrayList<>(changes.size());
        for (Change change : changes) {
            result.add(applyIgnores(change, ignores));
        }
        return result;
    }

    /**
     * Returns what {@link #compare(Contract, Contract, List)} leaves out because only one of the contracts can carry
     * it: the kinds of lines and the keys that occur in either contract and only one of the schemas declares.
     *
     * @param baseline the contract of the last release
     * @param current the contract being built
     * @return e.g. {@code param key example}, {@code type lines} or {@code section pattern}, in contract order; empty
     * when everything compares
     */
    public static List<String> notComparable(Contract baseline, Contract current) {
        Schema one = baseline.schema();
        Schema other = current.schema();
        Set<String> left = new LinkedHashSet<>();
        for (Contract contract : List.of(current, baseline)) {
            for (Entry entry : contract.entries()) {
                if (one.comparable(other, entry.kind())) {
                    entry.attributes().keySet().stream().filter(key -> !one.comparable(other, entry.kind(), key))
                        .forEach(key -> left.add(entry.kind().keyword() + " key " + key));
                } else {
                    left.add(entry.kind().section() ? "section " + entry.kind().keyword()
                        : entry.kind().keyword() + " lines");
                }
            }
        }
        return List.copyOf(left);
    }

    /**
     * Returns the level the changes need together: the highest level of the changes that are not ignored.
     *
     * @param changes the changes
     * @return the needed level
     */
    public static Level level(List<Change> changes) {
        Level level = Level.NONE;
        for (Change change : changes) {
            level = level.max(change.effectiveLevel());
        }
        return level;
    }

    /**
     * Returns a contract without the kinds of lines and the keys that only one of the schemas declares.
     */
    private static Contract comparable(Contract contract, Schema other) {
        Schema schema = contract.schema();
        List<Entry> kept = new ArrayList<>(contract.entries().size());
        for (Entry entry : contract.entries()) {
            if (schema.comparable(other, entry.kind())) {
                Map<String, String> attributes = new LinkedHashMap<>(entry.attributes());
                attributes.keySet().removeIf(key -> !schema.comparable(other, entry.kind(), key));
                kept.add(new Entry(entry.kind(), entry.name(), attributes));
            }
        }
        return new Contract(kept, schema);
    }

    private static Change applyIgnores(Change change, List<Ignore> ignores) {
        for (Ignore ignore : ignores) {
            if (ignore.matches(change.kind(), change.name(), change.key())) {
                return change.ignore(ignore.getJustification().strip());
            }
        }
        return change;
    }

    private static Change added(Entry entry) {
        Level level = Level.MINOR;
        String reason = "new " + entry.kind().keyword();
        if (Kind.PARAM.equals(entry.kind()) && "true".equals(entry.get("required")) && entry.get("default") == null
            && entry.get("expression") == null) {
            level = Level.MAJOR;
            reason = "new required parameter without a default; existing builds do not set it";
        }
        return new Change(entry.kind(), entry.name(), null, null, ContractFormat.format(entry), level, reason, null);
    }

    private static void compareAttributes(Entry old, Entry now, List<Change> changes) {
        if (!old.name().equals(now.name())) {
            changes.add(new Change(old.kind(), old.name(), "name", old.name(), now.name(), Level.MAJOR,
                "the plugin's artifactId changed", null));
        }
        Set<String> keys = new LinkedHashSet<>(old.attributes().keySet());
        keys.addAll(now.attributes().keySet());
        for (String key : keys) {
            String from = old.get(key);
            String to = now.get(key);
            String fromValue = withDefault(old.kind(), key, from);
            String toValue = withDefault(old.kind(), key, to);
            if ((Kind.PARAM.equals(old.kind()) || Kind.PROPERTY.equals(old.kind())) && ClassReader.VALUES.equals(key)
                && from != null && to != null) {
                compareConstants(old, from, to, changes);
            } else if (!Objects.equals(fromValue, toValue)) {
                Rule rule = rule(old.kind(), key, fromValue, toValue);
                changes.add(new Change(old.kind(), old.name(), key, from, to, rule.level(), rule.reason(), null));
            }
        }
    }

    /**
     * Compares the enum constants of a parameter, one change per constant: a configuration that uses a removed
     * constant fails, an added one is a new option.
     */
    private static void compareConstants(Entry old, String from, String to, List<Change> changes) {
        Set<String> before = constants(from);
        Set<String> after = constants(to);
        for (String constant : before) {
            if (!after.contains(constant)) {
                changes.add(new Change(old.kind(), old.name(), ClassReader.VALUES, constant, null, Level.MAJOR,
                    "configurations that use the constant fail", null));
            }
        }
        for (String constant : after) {
            if (!before.contains(constant)) {
                changes.add(new Change(old.kind(), old.name(), ClassReader.VALUES, null, constant, Level.MINOR,
                    "new constant", null));
            }
        }
    }

    private static Set<String> constants(String values) {
        Set<String> constants = new LinkedHashSet<>();
        for (String constant : values.split(",")) {
            if (!constant.isBlank()) {
                constants.add(constant.strip());
            }
        }
        return constants;
    }

    /** Returns the value of an attribute, or Maven's default when it is not set. */
    private static String withDefault(Kind kind, String key, String value) {
        return value == null && Kind.GOAL.equals(kind) ? DescriptorReader.GOAL_DEFAULTS.get(key) : value;
    }

    private static Rule rule(Kind kind, String key, String from, String to) {
        if (kind.section()) {
            return new Rule(Level.MAJOR, "changed; users that rely on it break");
        }
        return switch (kind.keyword()) {
            case "plugin" -> pluginRule(key, from, to);
            case "goal" -> goalRule(key, from, to);
            default -> paramRule(key, from, to);
        };
    }

    private static Rule pluginRule(String key, String from, String to) {
        return switch (key) {
            case "requiredJavaVersion" -> minimumRule("Java", from, to, Versions.compareJava(nz(from), nz(to)));
            case "requiredMavenVersion" -> minimumRule("Maven", from, to, Versions.compare(nz(from), nz(to)));
            case "goalPrefix" -> new Rule(Level.MAJOR, "command lines that use the prefix fail");
            default -> unknown();
        };
    }

    private static Rule minimumRule(String what, String from, String to, int comparison) {
        if (to == null) {
            return new Rule(Level.MINOR, "no minimum " + what + " version any more");
        }
        if (from == null || comparison < 0) {
            return new Rule(Level.MAJOR, "builds on an older " + what + " fail");
        }
        return comparison > 0
            ? new Rule(Level.MINOR, "minimum " + what + " version lowered")
            : new Rule(Level.PATCH, "same minimum " + what + " version, written differently");
    }

    private static Rule goalRule(String key, String from, String to) {
        return switch (key) {
            case "phase" -> new Rule(Level.MAJOR, "executions bound without a phase run at another time");
            case "aggregator" -> new Rule(Level.MAJOR, "the goal runs once per build instead of per module or back");
            case "requiresProject" -> flagRule(to, "the goal no longer runs without a project",
                "the goal also runs without a project");
            case "threadSafe" -> new Rule(Level.MINOR, "thread safety changed; Maven only warns in parallel builds");
            case "requiresDependencyResolution" -> scopeRule("resolves", from, to);
            case "requiresDependencyCollection" -> scopeRule("collects", from, to);
            case "requiresOnline" -> flagRule(to, "offline builds fail", "the goal also runs offline");
            case "executePhase", "executeGoal", "executeLifecycle" -> new Rule(Level.MAJOR,
                "the forked lifecycle runs other phases or goals before the goal");
            case "inheritedByDefault" -> new Rule(Level.MAJOR,
                "executions declared in a parent run in child modules differently");
            case "requiresDirectInvocation" -> flagRule(to, "executions bound to a phase fail",
                "the goal can also be bound to a phase");
            case "instantiationStrategy" -> new Rule(Level.PATCH, "instantiation strategy changed");
            case "deprecated" -> deprecatedRule(to);
            default -> unknown();
        };
    }

    private static Rule flagRule(String to, String nowRequired, String noLongerRequired) {
        return "true".equals(to) ? new Rule(Level.MAJOR, nowRequired) : new Rule(Level.MINOR, noLongerRequired);
    }

    private static Rule scopeRule(String verb, String from, String to) {
        Set<String> before = RESOLUTION_SCOPES.get(scope(from));
        Set<String> after = RESOLUTION_SCOPES.get(scope(to));
        if (before == null || after == null) {
            return new Rule(Level.MAJOR, "unknown dependency scope; treated as breaking");
        }
        if (before.equals(after)) {
            return new Rule(Level.PATCH, "same dependency scope, written differently");
        }
        if (before.containsAll(after)) {
            return new Rule(Level.MINOR, "the goal " + verb + " fewer dependencies");
        }
        String which = after.containsAll(before) ? " more" : " other";
        return new Rule(Level.MAJOR, "the goal " + verb + which + " dependencies; builds get slower or fail offline");
    }

    private static String scope(String value) {
        return value == null || value.isBlank() ? "none" : value.strip().toLowerCase(Locale.ROOT);
    }

    private static Rule paramRule(String key, String from, String to) {
        return switch (key) {
            case "type" -> from != null && to != null && TypeCompatibility.compatible(from, to)
                ? new Rule(Level.PATCH, "compatible type; configurations stay valid")
                : new Rule(Level.MAJOR, "existing values may no longer convert");
            case "required" -> "true".equals(to)
                ? new Rule(Level.MAJOR, "builds that do not set it fail")
                : new Rule(Level.MINOR, "no longer required");
            case "property" -> from == null
                ? new Rule(Level.MINOR, "new -D property")
                : new Rule(Level.MAJOR, "builds that set -D" + from + " are silently ignored");
            case "alias" -> from == null
                ? new Rule(Level.MINOR, "new alias")
                : new Rule(Level.MAJOR, "configurations that use the alias " + from + " fail");
            case "default" -> new Rule(Level.MAJOR, "builds that rely on the default behave differently");
            case "expression" -> new Rule(Level.MAJOR, "the value now comes from somewhere else");
            case ClassReader.VALUES -> from == null
                ? new Rule(Level.MINOR, "new enum constants")
                : new Rule(Level.MAJOR, "the enum constants are no longer known; configurations may fail");
            case "deprecated" -> deprecatedRule(to);
            default -> unknown();
        };
    }

    private static Rule deprecatedRule(String to) {
        return to != null
            ? new Rule(Level.MINOR, "deprecated; plan its removal for the next major release")
            : new Rule(Level.PATCH, "no longer deprecated");
    }

    private static Rule unknown() {
        return new Rule(Level.MAJOR, "unknown attribute; treated as breaking");
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    /** The level of an attribute change and why. */
    private record Rule(Level level, String reason) {
    }
}
