/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static com.soebes.itf.extension.assertj.MavenITAssertions.assertThat;

import com.soebes.itf.jupiter.extension.MavenGoal;
import com.soebes.itf.jupiter.extension.MavenJupiterExtension;
import com.soebes.itf.jupiter.extension.MavenProfile;
import com.soebes.itf.jupiter.extension.MavenProjectSources;
import com.soebes.itf.jupiter.extension.MavenRepository;
import com.soebes.itf.jupiter.extension.MavenTest;
import com.soebes.itf.jupiter.extension.SystemProperty;
import com.soebes.itf.jupiter.maven.MavenExecutionResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Integration tests: real Maven builds of small Maven plugin projects in {@code src/test/resources-its} that bind
 * pinkypromise.
 * <p>
 * Check the build result with {@code isSuccessful()} / {@code isFailure()}, not with the "BUILD FAILURE" log line,
 * which Maven 4 logs at ERROR level instead of INFO.
 * <p>
 * The tests share one local repository ({@code @MavenRepository}), so the fixture builds download their plugins once,
 * and run one after another, as Maven 3.6.3 does not lock a shared repository. The shared repository also carries
 * the baseline release: {@link #baseline_release_is_installed} installs version 1.0.0 of the {@code next_release}
 * plugin first, which the {@code resolved_*} tests resolve with {@code baselineVersion=1.0.0}, the way a release in a
 * remote repository is resolved. Running a {@code resolved_*} test alone fails. Likewise,
 * {@link #embedded_release_is_installed} installs version 1.0.0 of the {@code embedded_next_release} plugin with its
 * contract embedded, for {@link #embedded_baseline_is_compared}, and {@link #enum_release_is_installed} version 1.0.0
 * of the {@code enum_next_release} plugin, for {@link #enum_constants_are_compared}, and
 * {@link #sections_release_is_installed} version 1.0.0 of the {@code sections_next_release} plugin, for
 * {@link #extra_sections_are_compared}, and {@link #nested_release_is_installed} version 1.0.0 of the
 * {@code nested_next_release} plugin, for {@link #nested_properties_are_compared}, and
 * {@link #defaults_release_is_installed} version 1.0.0 of the {@code defaults_next_release} plugin, for
 * {@link #nested_defaults_are_compared}, and {@link #configuration_types_release_is_installed} version 1.0.0 of the
 * {@code configuration_types_next_release} plugin, for {@link #configuration_types_are_compared}.
 * <p>
 * Most tests build the shared {@code greeter} fixture with different {@code -D} properties and profiles: version
 * 1.1.0 of a plugin, with local baseline contracts of 1.0.0 in {@code baselines/}.
 */
@MavenJupiterExtension
@MavenRepository
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PinkypromiseIT {

    /** Release 1.1.0 of a plugin with {@code check} and {@code verify-dump} bound; see its {@code pom.xml}. */
    private static final String GREETER = "dev/nichar/pinkypromise/PinkypromiseIT/greeter";

    /**
     * Release 1.1.0 of the plugin {@code baseline_release_is_installed} installs as 1.0.0, with {@code check} bound.
     */
    private static final String NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/next_release";

    /**
     * Release 1.1.0 of the plugin {@code embedded_release_is_installed} installs as 1.0.0, with its contract embedded.
     */
    private static final String EMBEDDED_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/embedded_next_release";

    /**
     * Release 1.1.0 of the plugin {@code enum_release_is_installed} installs as 1.0.0, with other constants of its enum
     * parameter.
     */
    private static final String ENUM_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/enum_next_release";

    /**
     * Release 1.1.0 of the plugin {@code sections_release_is_installed} installs as 1.0.0, with a line of its extra
     * section {@code pattern} removed and one added.
     */
    private static final String SECTIONS_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/sections_next_release";

    /**
     * Release 1.1.0 of the plugin {@code nested_release_is_installed} installs as 1.0.0, with a renamed and an added
     * property of a parameter's type.
     */
    private static final String NESTED_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/nested_next_release";

    /**
     * Release 1.1.0 of the plugin {@code defaults_release_is_installed} installs as 1.0.0, with a changed initial value
     * of a property of a parameter's type.
     */
    private static final String DEFAULTS_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/defaults_next_release";

    /**
     * Release 1.1.0 of the plugin {@code configuration_types_release_is_installed} installs as 1.0.0, with a renamed
     * and an added property of the type a converter reads a parameter into.
     */
    private static final String CONFIGURATION_TYPES_NEXT_RELEASE = "dev/nichar/pinkypromise/PinkypromiseIT/"
        + "configuration_types_next_release";

    /** The warning for the bean of the {@code defaults_*} plugins without a no-arg constructor. */
    private static final String NO_ARG_CONSTRUCTOR_WARNING = "Cannot create dev.nichar.it.PostProcessorConfig with "
        + "its no-arg constructor, so the defaults of its properties are not in the contract: "
        + "java.lang.NoSuchMethodException: it has no no-arg constructor";

    /** The parameter line of {@code scan.scoringStrategy} without its constants. */
    private static final String SCORING_STRATEGY = "param scan.scoringStrategy type=dev.nichar.it.ScoringStrategy "
        + "required=false property=scoring.strategy default=AVERAGE";

    /** The verdict when the change needs a major release but the target allows only minor changes. */
    private static final String MAJOR_VERDICT = "Needs a major release, but the target version allows only minor "
        + "changes.";

    @MavenTest
    @MavenGoal("process-classes")
    @MavenGoal("pinkypromise:dump")
    void dump_writes_contract_file(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .anyMatch(line -> line.startsWith("Contract written: ") && line.endsWith("plugin-contract.txt"));
        final var contract = project(result).resolve("src/main/contract/plugin-contract.txt");
        // Read-only parameters (greet.internal) are not part of the contract; goals and parameters are sorted.
        Assertions.assertThat(Files.readAllLines(contract)).containsExactly(
            "# Plugin contract of dump-maven-plugin, generated from META-INF/maven/plugin.xml. Do not edit.",
            "# Regenerate with: mvn process-classes pinkypromise:dump",
            "plugin dump-maven-plugin goalPrefix=dump requiredJavaVersion=17 requiredMavenVersion=3.6.3",
            "goal greet phase=validate requiresProject=true aggregator=false threadSafe=true",
            "param greet.name type=java.lang.String required=false property=greet.name default=World",
            "param greet.times type=int required=false default=1",
            "goal wave requiresProject=false aggregator=false threadSafe=false",
            "param wave.hands type=java.util.List required=true");
    }

    /**
     * Without a baseline, {@code check} only says so, and {@code verify-dump} passes on the committed contract.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    void verify_without_baseline(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains(
                "No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range such as [0,), or pinkypromise.baseline to a local file.")
            .anyMatch(line -> line.startsWith("Contract file is up to date: "));
        Assertions.assertThat(project(result).resolve("target/pinkypromise-report.md")).doesNotExist();
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.contractFile", content = "contracts/stale.txt")
    void verify_dump_fails_on_stale_contract(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("Contract file is stale: "))
            .contains(
                "- param greet.name type=java.lang.String required=false property=greet.name default=Everyone",
                "+ param greet.greeting type=java.lang.String required=false property=greet.greeting default=Hello",
                "+ param greet.name type=java.lang.String required=false property=greet.name default=World")
            .noneMatch(line -> line.contains("greet.skip"))
            .anyMatch(line -> line.contains("The plugin contract changed; review the change and update stale.txt "
                + "with: mvn process-classes pinkypromise:dump"));
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/compatible.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void check_passes_on_compatible_change(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with compatible.txt: 1 change(s).")
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"))
            .contains("Needs: minor (allowed: minor).");
        assertThat(result).out().error().isEmpty();
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.md")))
            .contains("Needs: minor (allowed: minor).", "| minor | `param greet.greeting: added` |");
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"level\": \"minor\"", "\"violated\": false", "\"name\": \"greet.greeting\"");
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/breaking.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void check_fails_on_breaking_change(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("[major] param greet.name: property changed from name to greet.name"))
            .contains(MAJOR_VERDICT)
            .anyMatch(line -> line.contains("Plugin contract: " + MAJOR_VERDICT + " Revert the change, raise the "
                + "target version, or add an <ignore> with a justification."));
        // The minor change is within the allowed level, so it is logged at INFO.
        assertThat(result).out().info().anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.md")))
            .contains("**" + MAJOR_VERDICT + "**", "| major | `param greet.name: property changed from name to "
                + "greet.name` |");
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"level\": \"major\"", "\"allowed\": \"minor\"", "\"violated\": true",
                "\"kind\": \"param\", \"name\": \"greet.name\", \"key\": \"property\", \"old\": \"name\", "
                    + "\"new\": \"greet.name\", \"level\": \"major\"");
    }

    /**
     * An {@code <ignore>} accepts the renamed property, so only the minor change counts; the second ignore matches
     * nothing and warns.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @MavenProfile("ignores")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/breaking.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void check_passes_with_ignored_change(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .anyMatch(line -> line.startsWith("[major] param greet.name: property changed from name to greet.name")
                && line.endsWith(" - ignored: Prefixed like the other properties (#1)."))
            .contains("Needs: minor (allowed: minor).");
        assertThat(result).out().warn()
            .contains("Unused <ignore> greet.times: no matching change; remove it.")
            .noneMatch(line -> line.contains("<ignore> greet.name"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"violated\": false", "\"ignored\": true, \"justification\": \"Prefixed like the other "
                + "properties (#1).\"");
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/breaking.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    @SystemProperty(value = "pinkypromise.failOnViolation", content = "false")
    void check_only_warns_without_fail_on_violation(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().error().contains(MAJOR_VERDICT);
        assertThat(result).out().warn()
            .anyMatch(line -> line.startsWith("Plugin contract: " + MAJOR_VERDICT));
        Assertions.assertThat(project(result).resolve("target/pinkypromise-report.json")).exists();
    }

    /**
     * A declared behavior change counts like a detected one; with a local baseline file its version is unknown, so
     * every declaration counts.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @MavenProfile("behavior-change")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/compatible.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void check_fails_on_declared_behavior_change(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().warn()
            .contains("Baseline version unknown; counting greet.name since 1.1.0 (major): Greets in upper case (#2).");
        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("[major] param greet.name: behavior changed: Greets in upper case (#2)."))
            .contains(MAJOR_VERDICT);
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"key\": \"behavior\"");
    }

    /**
     * {@code pinkypromise.skip} skips every goal, even with a stale contract file and a breaking change.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.skip", content = "true")
    @SystemProperty(value = "pinkypromise.contractFile", content = "contracts/stale.txt")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/breaking.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void skip_skips_every_goal(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .filteredOn("Skipped."::equals)
            .hasSize(2);
        Assertions.assertThat(project(result).resolve("target/pinkypromise-report.md")).doesNotExist();
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/compatible.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    @SystemProperty(value = "pinkypromise.targetVersion", content = "1.2.0")
    void allowed_level_and_target_version_are_exclusive(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.contains("Set pinkypromise.allowedLevel or pinkypromise.targetVersion, not both"));
    }

    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/compatible.txt")
    void local_baseline_needs_allowed_level(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.contains("With a local pinkypromise.baseline, set pinkypromise.allowedLevel: the "
                + "baseline version is unknown"));
    }

    /**
     * Goals on a project that is not a Maven plugin are skipped, even with a baseline that does not exist.
     */
    @MavenTest
    @MavenGoal("verify")
    void jar_project_is_skipped(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .filteredOn("Skipped: not a Maven plugin (packaging jar)."::equals)
            .hasSize(3);
    }

    /**
     * Installs release 1.0.0 into the shared local repository, for the {@code resolved_*} tests.
     */
    @MavenTest
    @Order(1)
    @MavenGoal("install")
    void baseline_release_is_installed(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        Assertions.assertThat(result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/release-maven-plugin/1.0.0/release-maven-plugin-1.0.0.jar")).isRegularFile();
    }

    /**
     * The baseline 1.0.0 is resolved from the repositories; from 1.0.0 to the project version 1.1.0, minor changes
     * are allowed.
     */
    @MavenTest
    @Order(2)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void resolved_baseline_allows_minor_change(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        // Release 1.0.0 has no embedded contract: its plugin.xml is the baseline, as before pinkypromise:embed.
        assertThat(result).out().info()
            .contains("Baseline contract: META-INF/maven/plugin.xml in release-maven-plugin-1.0.0.jar.",
                "Plugin contract compared with 1.0.0: 1 change(s).")
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"))
            .contains("Needs: minor (allowed: minor).")
            .noneMatch(line -> line.startsWith("Not comparable"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"baseline\": \"1.0.0\"");
    }

    /**
     * A behavior change since 1.0.0 is already in the 1.0.0 baseline, so it does not count.
     */
    @MavenTest
    @Order(3)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @MavenProfile("behavior-change-in-baseline")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void resolved_baseline_has_older_behavior_change(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with 1.0.0: 1 change(s).", "Needs: minor (allowed: minor).");
        assertThat(result).out().plain().noneMatch(line -> line.contains("behavior changed"));
    }

    /**
     * A behavior change since 1.1.0 is not in the 1.0.0 baseline: major by default, so 1.1.0 is not enough.
     */
    @MavenTest
    @Order(4)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @MavenProfile("behavior-change-in-target")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void resolved_baseline_misses_newer_behavior_change(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("[major] param greet.name: behavior changed: Greets in upper case (#2)."))
            .contains(MAJOR_VERDICT);
        assertThat(result).out().warn().noneMatch(line -> line.startsWith("Baseline version unknown"));
    }

    @MavenTest
    @Order(5)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    @SystemProperty(value = "pinkypromise.targetVersion", content = "1.0.0")
    void resolved_target_not_higher_than_baseline(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.contains("The target version 1.0.0 is not higher than the baseline 1.0.0; set "
                + "pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel"));
    }

    @MavenTest
    @Order(6)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "0.9.0")
    void resolved_baseline_missing(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .anyMatch(line -> line.contains("Cannot resolve the baseline dev.nichar.it:release-maven-plugin:0.9.0. "
                + "Offline, set pinkypromise.baseline to a local JAR, plugin.xml or contract file."));
    }

    /**
     * A range selects the highest release in it, resolved from the repository metadata: 1.0.0, below the project
     * version 1.1.0.
     */
    @MavenTest
    @Order(7)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "[1.0,)")
    void resolved_range_selects_highest_release(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Baseline: 1.0.0, the highest release in [1.0,).",
                "Plugin contract compared with 1.0.0: 1 change(s).", "Needs: minor (allowed: minor).");
    }

    /**
     * A range without a release, e.g. a new release line, skips the check.
     */
    @MavenTest
    @Order(8)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "[2.0,)")
    void resolved_empty_range_skips(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("No release in [2.0,): nothing to compare before the first release of the line.");
        Assertions.assertThat(project(result).resolve("target/pinkypromise-report.md")).doesNotExist();
    }

    /**
     * Installs release 1.0.0 with its contract embedded by {@code pinkypromise:embed} into the shared local
     * repository, for {@link #embedded_baseline_is_compared}.
     */
    @MavenTest
    @Order(9)
    @MavenGoal("install")
    void embedded_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info().anyMatch(line -> line.startsWith("Contract embedded: ")
            && line.replace('\\', '/').endsWith("target/classes/META-INF/pinkypromise/plugin-contract.txt"));
        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/embedded-maven-plugin/1.0.0/embedded-maven-plugin-1.0.0.jar");
        Assertions.assertThat(embeddedContract(jar))
            .contains("param greet.name type=java.lang.String required=false property=greet.name default=World")
            .noneMatch(line -> line.contains("greet.greeting"));
    }

    /**
     * Release 1.1.0 compared with 1.0.0 through the contract embedded in the 1.0.0 JAR. The 1.1.0 JAR embeds its own
     * contract, equal to the contract file {@code dump} writes apart from comments.
     */
    @MavenTest
    @Order(10)
    @MavenProjectSources(sources = EMBEDDED_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void embedded_baseline_is_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains(
                "Baseline contract: META-INF/pinkypromise/plugin-contract.txt in embedded-maven-plugin-1.0.0.jar.",
                "Plugin contract compared with 1.0.0: 1 change(s).", "Needs: minor (allowed: minor).")
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"))
            .noneMatch(line -> line.startsWith("Not comparable"));
        final var embedded = embeddedContract(project(result).resolve("target/embedded-maven-plugin-1.1.0.jar"));
        final var committed = Files.readAllLines(project(result).resolve("src/main/contract/plugin-contract.txt"));
        Assertions.assertThat(embedded).anyMatch(line -> line.startsWith("# keys param: "));
        Assertions.assertThat(withoutComments(embedded)).isEqualTo(withoutComments(committed))
            .contains(
                "param greet.greeting type=java.lang.String required=false property=greet.greeting default=Hello");
    }

    /**
     * {@code ci=github} on a pull request into {@code release/1.0.x}: the failsafe configuration in this project's
     * {@code pom.xml} sets {@code GITHUB_EVENT_NAME} and {@code GITHUB_BASE_REF} for the fixture builds. The default
     * branch rules give the latest 1.0 release as the baseline and allow only patch changes, so the added parameter
     * fails.
     */
    @MavenTest
    @Order(11)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.ci", content = "github")
    void github_ci_derives_baseline_and_level(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().info()
            .contains("Branch rules: base branch release/1.0.x (GITHUB_BASE_REF) matches the rule release/{X}.{Y}.x: "
                + "baseline [1.0,1.1), allowed level patch.", "Baseline: 1.0.0, the highest release in [1.0,1.1).",
                "Plugin contract compared with 1.0.0: 1 change(s).");
        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"))
            .contains("Needs a minor release, but the target version allows only patch changes.");
    }

    /**
     * Custom {@code <branchRules>} in the POM and an explicit {@code baseBranch}, without any CI:
     * {@code maintenance-1.0} gives the latest 1.0 release as the baseline and allows only patch changes, so the added
     * parameter fails.
     */
    @MavenTest
    @Order(20)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @MavenProfile("branch-rules")
    @SystemProperty(value = "pinkypromise.baseBranch", content = "maintenance-1.0")
    void branch_rules_derive_baseline_and_level(final MavenExecutionResult result) {
        assertThat(result).isFailure();

        assertThat(result).out().info()
            .contains("Branch rules: base branch maintenance-1.0 (pinkypromise.baseBranch) matches the rule "
                + "maintenance-{X}.{Y}: baseline [1.0,1.1), allowed level patch.",
                "Baseline: 1.0.0, the highest release in [1.0,1.1).",
                "Plugin contract compared with 1.0.0: 1 change(s).");
        assertThat(result).out().error()
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"))
            .contains("Needs a minor release, but the target version allows only patch changes.");
    }

    /**
     * The custom rule {@code develop} with its {@code majorMilestone}: a milestone {@code 2.0.0} allows major
     * changes, so the added parameter passes.
     */
    @MavenTest
    @Order(21)
    @MavenProjectSources(sources = NEXT_RELEASE)
    @MavenGoal("verify")
    @MavenProfile("branch-rules")
    @SystemProperty(value = "pinkypromise.baseBranch", content = "develop")
    @SystemProperty(value = "pinkypromise.milestone", content = "2.0.0")
    void branch_rules_major_milestone_allows_major(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Branch rules: base branch develop (pinkypromise.baseBranch) matches the rule develop, milestone "
                + "2.0.0 (pinkypromise.milestone): baseline [0,1.1), allowed level major.",
                "Baseline: 1.0.0, the highest release in [0,1.1).", "Needs: minor (allowed: major).");
    }

    /**
     * Installs release 1.0.0 of a plugin with an enum parameter and its contract embedded, with the enum constants, for
     * {@link #enum_constants_are_compared}.
     */
    @MavenTest
    @Order(12)
    @MavenGoal("install")
    void enum_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().warn().noneMatch(line -> line.startsWith("Cannot load "));
        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/enum-maven-plugin/1.0.0/enum-maven-plugin-1.0.0.jar");
        Assertions.assertThat(embeddedContract(jar))
            .contains("# keys param: alias type required property expression default deprecated values",
                SCORING_STRATEGY + " values=AVERAGE,GATEKEEPER,GEOMETRIC");
    }

    /**
     * Release 1.1.0 compared with the contract embedded in 1.0.0: a removed enum constant is major, an added one minor.
     * The committed contract file has no constants, as in facepalm's format; the embedded contract has them.
     */
    @MavenTest
    @Order(13)
    @MavenProjectSources(sources = ENUM_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void enum_constants_are_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .contains("[major] param scan.scoringStrategy: values=GATEKEEPER removed (configurations that use the "
                + "constant fail)", MAJOR_VERDICT);
        assertThat(result).out().info()
            .contains("Plugin contract compared with 1.0.0: 3 change(s).",
                "[minor] param scan.scoringStrategy: values=ROOT_MEAN_SQUARE added (new constant)",
                "[minor] param scan.scoringStrategy: values=WEIGHTED_QUADRATIC added (new constant)")
            .noneMatch(line -> line.startsWith("Not comparable"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"key\": \"values\", \"old\": \"GATEKEEPER\", \"new\": null, \"level\": \"major\"");
        Assertions.assertThat(Files.readAllLines(project(result).resolve("src/main/contract/plugin-contract.txt")))
            .contains(SCORING_STRATEGY);
        Assertions.assertThat(embeddedContract(project(result).resolve("target/enum-maven-plugin-1.1.0.jar")))
            .contains(SCORING_STRATEGY + " values=AVERAGE,GEOMETRIC,ROOT_MEAN_SQUARE,WEIGHTED_QUADRATIC");
    }

    /**
     * A baseline without the enum constants, as a release without an embedded contract: no constants are compared,
     * they are listed once as not comparable.
     */
    @MavenTest
    @MavenProjectSources(sources = ENUM_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/descriptor-1.0.0.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void enum_constants_need_an_embedded_baseline(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with descriptor-1.0.0.txt: 0 change(s).",
                "Not comparable with descriptor-1.0.0.txt, as only one of the contracts can have them: param key "
                    + "values.",
                "Needs: none (allowed: minor).")
            .noneMatch(line -> line.contains("values="));
    }

    /**
     * Installs release 1.0.0 of a plugin with the extra section {@code pattern} in its JAR, for
     * {@link #extra_sections_are_compared}.
     */
    @MavenTest
    @Order(14)
    @MavenGoal("install")
    void sections_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/sections-maven-plugin/1.0.0/sections-maven-plugin-1.0.0.jar");
        try (var zip = new ZipFile(jar.toFile())) {
            Assertions.assertThat(zip.getEntry("META-INF/pinkypromise/extra/pattern.txt")).isNotNull();
        }
    }

    /**
     * Release 1.1.0 compared with the extra section {@code pattern} in the 1.0.0 JAR: the removed line is major, the
     * added one minor.
     */
    @MavenTest
    @Order(15)
    @MavenProjectSources(sources = SECTIONS_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void extra_sections_are_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .contains("[major] pattern Generic Secret: removed (removed; users that rely on it break)", MAJOR_VERDICT);
        assertThat(result).out().info()
            .contains("Extra sections compared: pattern.", "Plugin contract compared with 1.0.0: 2 change(s).",
                "[minor] pattern Groq API Key: added (new pattern)")
            .noneMatch(line -> line.startsWith("Not comparable"));
        assertThat(result).out().warn().noneMatch(line -> line.startsWith("Extra section "));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"kind\": \"pattern\", \"name\": \"Generic Secret\", \"key\": null");
    }

    /**
     * A baseline without extra sections, as a release built before its build wrote them: the section is not compared,
     * it is listed once as not comparable.
     */
    @MavenTest
    @MavenProjectSources(sources = SECTIONS_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/descriptor-1.0.0.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void extra_sections_need_a_baseline_with_them(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with descriptor-1.0.0.txt: 0 change(s).",
                "Not comparable with descriptor-1.0.0.txt, as only one of the contracts can have them: section "
                    + "pattern.",
                "Needs: none (allowed: minor).")
            .noneMatch(line -> line.startsWith("Extra sections compared"));
    }

    /**
     * Installs release 1.0.0 of a plugin with parameters of bean types and its contract embedded, with the properties
     * of the beans, for {@link #nested_properties_are_compared}.
     */
    @MavenTest
    @Order(16)
    @MavenGoal("install")
    void nested_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().warn().noneMatch(line -> line.startsWith("Cannot ") || line.startsWith("The "
            + "properties of "));
        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/nested-maven-plugin/1.0.0/nested-maven-plugin-1.0.0.jar");
        Assertions.assertThat(embeddedContract(jar)).contains("# keys property: type values default");
        Assertions.assertThat(withoutComments(embeddedContract(jar))).containsSequence(
            "param scan.patterns type=dev.nichar.it.PatternConfig required=false",
            "property scan.patterns.disabledPatterns type=java.util.Set",
            "property scan.patterns.overrides type=java.util.List",
            "property scan.patterns.overrides.confidence type=java.lang.Integer",
            "property scan.patterns.overrides.multiLine type=boolean default=false",
            "property scan.patterns.overrides.name type=java.lang.String",
            "property scan.patterns.overrides.regex type=java.lang.String",
            "property scan.patterns.overrides.risk type=java.lang.Integer",
            "property scan.patterns.overrides.variants type=java.util.List",
            "param scan.scoring type=dev.nichar.it.ScoringConfig required=false",
            "property scan.scoring.errorThreshold type=int default=80",
            "property scan.scoring.strategy type=dev.nichar.it.ScoringStrategy "
                + "values=AVERAGE,GEOMETRIC,WEIGHTED_QUADRATIC default=AVERAGE",
            "property scan.scoring.warningThreshold type=int default=40",
            "param scan.skipDirs type=java.util.List required=false")
            .noneMatch(line -> line.contains("activePatterns") || line.startsWith("property scan.skipDirs."));
    }

    /**
     * Release 1.1.0 compared with the contract embedded in 1.0.0: a renamed property is major (removed), an added one
     * minor. The committed contract file has no properties, as in facepalm's format; the embedded contract has them.
     */
    @MavenTest
    @Order(17)
    @MavenProjectSources(sources = NESTED_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void nested_properties_are_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .contains("[major] property scan.patterns.overrides.multiLine: removed (removed; builds that use it fail)",
                MAJOR_VERDICT);
        assertThat(result).out().info()
            .contains("Plugin contract compared with 1.0.0: 3 change(s).",
                "[minor] property scan.patterns.overrides.description: added (new property)",
                "[minor] property scan.patterns.overrides.multiline: added (new property)")
            .noneMatch(line -> line.startsWith("Not comparable"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"kind\": \"property\", \"name\": \"scan.patterns.overrides.multiLine\"");
        Assertions.assertThat(Files.readAllLines(project(result).resolve("src/main/contract/plugin-contract.txt")))
            .contains("param scan.patterns type=dev.nichar.it.PatternConfig required=false")
            .noneMatch(line -> line.startsWith("property "));
        Assertions.assertThat(embeddedContract(project(result).resolve("target/nested-maven-plugin-1.1.0.jar")))
            .contains("property scan.patterns.overrides.description type=java.lang.String",
                "property scan.patterns.overrides.multiline type=boolean default=false");
    }

    /**
     * Installs release 1.0.0 of a plugin whose beans have field initializers, with its contract embedded, with the
     * defaults of the properties, for {@link #nested_defaults_are_compared}. A bean without a no-arg constructor is
     * skipped with one warning, and the build passes.
     */
    @MavenTest
    @Order(18)
    @MavenGoal("install")
    void defaults_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().warn().containsOnlyOnce(NO_ARG_CONSTRUCTOR_WARNING);
        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/defaults-maven-plugin/1.0.0/defaults-maven-plugin-1.0.0.jar");
        Assertions.assertThat(embeddedContract(jar)).contains("# keys property: type values default");
        Assertions.assertThat(withoutComments(embeddedContract(jar))).containsSequence(
            "param scan.evaluators type=dev.nichar.it.EvaluatorConfig required=false",
            "property scan.evaluators.highRiskExtensions type=java.util.Set default=.env,.properties,.yaml,.yml",
            "property scan.evaluators.interpolationPattern type=java.lang.String",
            "property scan.evaluators.reportDir type=java.io.File default=target/facepalm",
            "property scan.evaluators.testPathMarkers type=java.util.List default=test,mock,spec",
            "param scan.postProcessing type=dev.nichar.it.PostProcessorConfig required=false",
            "property scan.postProcessing.name type=java.lang.String",
            "property scan.postProcessing.order type=int",
            "param scan.scoring type=dev.nichar.it.ScoringConfig required=false",
            "property scan.scoring.errorThreshold type=int default=80",
            "property scan.scoring.failOnError type=boolean default=true",
            "property scan.scoring.strategy type=dev.nichar.it.ScoringStrategy "
                + "values=AVERAGE,GEOMETRIC,WEIGHTED_QUADRATIC default=WEIGHTED_QUADRATIC",
            "property scan.scoring.warningThreshold type=int default=40");
    }

    /**
     * Release 1.1.0 compared with the contract embedded in 1.0.0: a changed field initializer of a property is major,
     * as for a parameter default.
     */
    @MavenTest
    @Order(19)
    @MavenProjectSources(sources = DEFAULTS_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void nested_defaults_are_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .contains("[major] property scan.scoring.errorThreshold: default changed from 80 to 70 (builds that rely "
                + "on the default behave differently)", MAJOR_VERDICT);
        assertThat(result).out().info()
            .contains("Plugin contract compared with 1.0.0: 1 change(s).")
            .noneMatch(line -> line.startsWith("Not comparable"));
        assertThat(result).out().warn().contains(NO_ARG_CONSTRUCTOR_WARNING);
        Assertions.assertThat(embeddedContract(project(result).resolve("target/defaults-maven-plugin-1.1.0.jar")))
            .contains("property scan.scoring.errorThreshold type=int default=70");
    }

    /**
     * Installs release 1.0.0 of a plugin whose converter reads a parameter into another type than the declared one,
     * with its contract embedded: {@code configurationTypes} maps the parameter to that type, whose properties are in
     * the contract, for {@link #configuration_types_are_compared}.
     */
    @MavenTest
    @Order(22)
    @MavenGoal("install")
    void configuration_types_release_is_installed(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().warn().noneMatch(line -> line.startsWith("Cannot ") || line.startsWith("The "
            + "properties of "));
        final var jar = result.getMavenProjectResult().getTargetCacheDirectory()
            .resolve("dev/nichar/it/configuration-types-maven-plugin/1.0.0/configuration-types-maven-plugin-1.0.0.jar");
        Assertions.assertThat(withoutComments(embeddedContract(jar))).containsSequence(
            "param scan.patterns type=dev.nichar.it.PatternConfig required=false",
            "property scan.patterns.disabledPatterns type=java.util.Set",
            "property scan.patterns.overrides type=java.util.List",
            "property scan.patterns.overrides.confidence type=java.lang.Integer",
            "property scan.patterns.overrides.multiLine type=boolean default=false",
            "property scan.patterns.overrides.name type=java.lang.String",
            "property scan.patterns.overrides.regex type=java.lang.String",
            "property scan.patterns.overrides.risk type=java.lang.Integer");
    }

    /**
     * Release 1.1.0 compared with the contract embedded in 1.0.0, both read through the mapping: a renamed property of
     * the type the converter reads is major (removed), an added one minor.
     */
    @MavenTest
    @Order(23)
    @MavenProjectSources(sources = CONFIGURATION_TYPES_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baselineVersion", content = "1.0.0")
    void configuration_types_are_compared(final MavenExecutionResult result) throws IOException {
        assertThat(result).isFailure();

        assertThat(result).out().error()
            .contains("[major] property scan.patterns.overrides.multiLine: removed (removed; builds that use it fail)",
                MAJOR_VERDICT);
        assertThat(result).out().info()
            .contains("Plugin contract compared with 1.0.0: 3 change(s).",
                "[minor] property scan.patterns.overrides.description: added (new property)",
                "[minor] property scan.patterns.overrides.multiline: added (new property)")
            .noneMatch(line -> line.startsWith("Not comparable"));
        Assertions.assertThat(embeddedContract(project(result)
            .resolve("target/configuration-types-maven-plugin-1.1.0.jar")))
            .contains("param scan.patterns type=dev.nichar.it.PatternConfig required=false",
                "property scan.patterns.overrides.description type=java.lang.String");
    }

    /**
     * Without {@code configurationTypes}, the properties of the declared type are read: it has final fields only, so
     * the properties the converter reads are not in the contract.
     */
    @MavenTest
    @MavenProjectSources(sources = CONFIGURATION_TYPES_NEXT_RELEASE)
    @MavenGoal("package")
    @SystemProperty(value = "noConfigurationTypes", content = "true")
    void configuration_types_unmapped_parameter_has_no_properties(final MavenExecutionResult result)
            throws IOException {
        assertThat(result).isSuccessful();

        Assertions.assertThat(withoutComments(embeddedContract(project(result)
            .resolve("target/configuration-types-maven-plugin-1.1.0.jar"))))
            .contains("param scan.patterns type=dev.nichar.it.PatternConfig required=false")
            .noneMatch(line -> line.startsWith("property scan.patterns."));
    }

    /**
     * Goals with a custom configurator, as facepalm's: {@code embed} warns once about the goal with a parameter of a
     * bean type, whose properties a converter may read from another type, and not about the goal without one. The
     * configurator is not part of the contract. Only pinkypromise's own line is asserted, as Maven 4 logs warnings of
     * its own.
     */
    @MavenTest
    @Order(30)
    @MavenGoal("process-classes")
    void custom_configurator_is_warned_about(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().warn()
            .contains("Goal scan uses the custom configurator comma-separated, so the properties of scan.scoring may "
                + "not match the POM configuration: map the type its converter reads with <configurationTypes>.")
            .noneMatch(line -> line.startsWith("Goal report "));
        Assertions.assertThat(Files.readString(project(result).resolve(
            "target/classes/META-INF/pinkypromise/plugin-contract.txt")))
            .contains("property scan.scoring.errorThreshold type=int default=80").doesNotContain("comma-separated");
    }

    /**
     * A baseline without properties, as a release without an embedded contract: no properties are compared, they are
     * listed once as not comparable.
     */
    @MavenTest
    @MavenProjectSources(sources = NESTED_NEXT_RELEASE)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/descriptor-1.0.0.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void nested_properties_need_an_embedded_baseline(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with descriptor-1.0.0.txt: 0 change(s).",
                "Not comparable with descriptor-1.0.0.txt, as only one of the contracts can have them: property "
                    + "lines.",
                "Needs: none (allowed: minor).")
            .noneMatch(line -> line.contains("] property "));
    }

    /**
     * A baseline that declares it cannot carry parameter defaults, as one embedded by an older pinkypromise: the
     * defaults are not compared, but listed once as not comparable.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/older-schema.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    void check_leaves_out_keys_the_baseline_cannot_have(final MavenExecutionResult result) throws IOException {
        assertThat(result).isSuccessful();

        assertThat(result).out().info()
            .contains("Plugin contract compared with older-schema.txt: 1 change(s).",
                "Not comparable with older-schema.txt, as only one of the contracts can have them: param key default.",
                "Needs: minor (allowed: minor).")
            .anyMatch(line -> line.startsWith("[minor] param greet.greeting: added"));
        Assertions.assertThat(Files.readString(project(result).resolve("target/pinkypromise-report.json")))
            .contains("\"notComparable\": [\"param key default\"]");
    }

    /**
     * GitHub annotations are printed to standard output at the start of a line, without the Maven log prefix, on
     * every Maven version; Maven 4 would prefix {@code System.out} of plugins with {@code [INFO] [stdout]}. Outside
     * GitHub Actions there is no workspace, so they carry no file; on GitHub Actions the
     * forked build inherits one, so only the part after the file is asserted.
     */
    @MavenTest
    @MavenProjectSources(sources = GREETER)
    @MavenGoal("verify")
    @SystemProperty(value = "pinkypromise.baseline", content = "baselines/breaking.txt")
    @SystemProperty(value = "pinkypromise.allowedLevel", content = "minor")
    @SystemProperty(value = "pinkypromise.failOnViolation", content = "false")
    @SystemProperty(value = "pinkypromise.githubAnnotations", content = "true")
    void check_prints_github_annotations(final MavenExecutionResult result) {
        assertThat(result).isSuccessful();

        assertThat(result).out().plain()
            .contains("::warning title=Plugin contract::" + MAJOR_VERDICT)
            .anyMatch(line -> line.startsWith("::warning ") && line.endsWith("title=Plugin contract (major)::param "
                + "greet.name: property changed from name to greet.name (builds that set -Dname are silently "
                + "ignored)"));
    }

    /**
     * The lines of the contract embedded in a plugin JAR.
     */
    private static List<String> embeddedContract(final Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            final ZipEntry entry = zip.getEntry("META-INF/pinkypromise/plugin-contract.txt");
            Assertions.assertThat(entry).as("embedded contract in %s", jar).isNotNull();
            try (InputStream in = zip.getInputStream(entry)) {
                return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R"));
            }
        }
    }

    private static List<String> withoutComments(final List<String> lines) {
        return lines.stream().filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
    }

    /**
     * The copy of the fixture project the build ran in.
     */
    private static Path project(final MavenExecutionResult result) {
        return result.getMavenProjectResult().getTargetProjectDirectory();
    }
}
