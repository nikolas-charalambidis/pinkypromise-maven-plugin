/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static dev.nichar.pinkypromise.MojoHarness.set;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.nichar.pinkypromise.branch.BranchRule;
import dev.nichar.pinkypromise.contract.ClassReader;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import dev.nichar.pinkypromise.contract.Schema;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.DefaultMavenExecutionResult;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.ArtifactResult;
import org.eclipse.aether.resolution.VersionRangeRequest;
import org.eclipse.aether.resolution.VersionRangeResolutionException;
import org.eclipse.aether.resolution.VersionRangeResult;
import org.eclipse.aether.util.version.GenericVersionScheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CheckMojoTest {

    /** Release 1.0.0: without {@code run.greeting}, so 1.1.0 adds an optional parameter (minor). */
    private static final String COMPATIBLE = """
                                             plugin demo-maven-plugin goalPrefix=demo
                                             goal run
                                             param run.name type=java.lang.String required=false property=demo.name default=World
                                             """;

    /** Release 1.0.0 where the property of {@code run.name} was {@code name}: renaming it is major. */
    private static final String BREAKING = COMPATIBLE.replace("property=demo.name", "property=name");

    private static final String MAJOR_VERDICT = "Needs a major release, but the target version allows only minor "
        + "changes.";

    @TempDir
    Path dir;

    private final MojoHarness harness = new MojoHarness();

    /** The request the resolver got, if any. */
    private final AtomicReference<ArtifactRequest> resolved = new AtomicReference<>();

    /** The baseline JAR the resolver returns, or {@code null} to fail. */
    private Path baselineJar;

    /** The versions the resolver finds for a range, or {@code null} to fail. */
    private List<String> rangeVersions = List.of();

    /** The range request the resolver got, if any. */
    private final AtomicReference<VersionRangeRequest> range = new AtomicReference<>();

    /** The environment the Mojo sees instead of the real one. */
    private final Map<String, String> environment = new HashMap<>();

    /** What the Mojo prints to standard output. */
    private final ByteArrayOutputStream console = new ByteArrayOutputStream();

    private CheckMojo mojo;

    @BeforeEach
    void setUp() throws IOException {
        mojo = harness.prepare(new CheckMojo(resolver()), dir.resolve("plugin.xml"));
        set(mojo, "session", new MavenSession(null, (RepositorySystemSession) null, new DefaultMavenExecutionRequest(),
            new DefaultMavenExecutionResult()));
        set(mojo, "outputDirectory", dir.resolve("out").toFile());
        set(mojo, "failOnViolation", true);
        set(mojo, "githubSummary", true);
        // Never the real environment, so the tests behave the same on CI and never touch the CI job's summary.
        mojo.environment = environment::get;
        mojo.console = new PrintStream(console, true, StandardCharsets.UTF_8);
    }

    private RepositorySystem resolver() {
        return (RepositorySystem) Proxy.newProxyInstance(RepositorySystem.class.getClassLoader(),
            new Class<?>[] {
                RepositorySystem.class }, (proxy, method, args) -> {
                    if ("resolveVersionRange".equals(method.getName())) {
                        return versions((VersionRangeRequest) args[1]);
                    }
                    if (!"resolveArtifact".equals(method.getName())) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    ArtifactRequest request = (ArtifactRequest) args[1];
                    resolved.set(request);
                    if (baselineJar == null) {
                        throw new ArtifactResolutionException(List.of(new ArtifactResult(request)));
                    }
                    return new ArtifactResult(request).setArtifact(request.getArtifact().setFile(baselineJar.toFile()));
                });
    }

    private VersionRangeResult versions(VersionRangeRequest request) throws Exception {
        range.set(request);
        VersionRangeResult result = new VersionRangeResult(request);
        if (rangeVersions == null) {
            throw new VersionRangeResolutionException(result);
        }
        GenericVersionScheme scheme = new GenericVersionScheme();
        for (String version : rangeVersions) {
            result.addVersion(scheme.parseVersion(version));
        }
        return result;
    }

    private List<String> console() {
        String out = console.toString(StandardCharsets.UTF_8);
        return out.isEmpty() ? List.of() : List.of(out.split("\\R"));
    }

    private void localBaseline(String contract, String allowedLevel) throws IOException {
        Path file = dir.resolve("baseline.txt");
        Files.writeString(file, contract, StandardCharsets.UTF_8);
        set(mojo, "baseline", file.toFile());
        set(mojo, "allowedLevel", allowedLevel);
    }

    /** A release 1.0.0 JAR whose descriptor lacks {@code run.greeting}. */
    private Path jar() throws IOException {
        String descriptor = MojoHarness.DESCRIPTOR
            .replaceAll("(?s)<parameter>\\s*<name>greeting.*?</parameter>", "")
            .replaceAll("<greeting [^\n]*\n", "");
        Path jar = dir.resolve("demo-maven-plugin-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("META-INF/maven/plugin.xml"));
            zip.write(descriptor.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return jar;
    }

    private String report(String extension) throws IOException {
        return Files.readString(dir.resolve("out/pinkypromise-report." + extension));
    }

    @Test
    void withoutBaselineDoesNothing() throws Exception {
        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range such as [0,), or pinkypromise.baseline to a local file.");
        assertThat(dir.resolve("out")).doesNotExist();
    }

    @Test
    void compatibleChangePassesAndWritesTheReports() throws Exception {
        localBaseline(COMPATIBLE, "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Plugin contract compared with baseline.txt: 1 change(s).",
            "[minor] param run.greeting: added (new param)", "Needs: minor (allowed: minor).");
        assertThat(harness.lines("error")).isEmpty();
        assertThat(report("md")).contains("| minor | `param run.greeting: added` |");
        assertThat(report("json")).contains("\"baseline\": \"baseline.txt\"", "\"violated\": false");
    }

    @Test
    void breakingChangeFails() throws IOException {
        localBaseline(BREAKING, "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessage("Plugin contract: " + MAJOR_VERDICT + " Revert the change, raise the target version, or add "
                + "an <ignore> with a justification.");
        assertThat(harness.lines("error")).contains(MAJOR_VERDICT)
            .anyMatch(line -> line.startsWith("[major] param run.name: property changed from name to demo.name"));
        assertThat(harness.lines("info")).anyMatch(line -> line.startsWith("[minor] param run.greeting: added"));
        assertThat(report("json")).contains("\"violated\": true");
    }

    @Test
    void breakingChangeOnlyWarnsWithoutFailOnViolation() throws Exception {
        localBaseline(BREAKING, "minor");
        set(mojo, "failOnViolation", false);

        mojo.execute();

        assertThat(harness.lines("warn")).singleElement().asString().startsWith("Plugin contract: " + MAJOR_VERDICT);
    }

    @Test
    void ignoreAcceptsTheChangeAndUnusedIgnoresWarn() throws Exception {
        localBaseline(BREAKING, "minor");
        set(mojo, "ignores", List.of(new Ignore("run.name", "property", "Prefixed (#1)."),
            new Ignore("run.other", null, "Unused."), new Ignore("run.greeting", "default", "Unused as well.")));

        mojo.execute();

        assertThat(harness.lines("info"))
            .anyMatch(line -> line.endsWith(" - ignored: Prefixed (#1)."))
            .contains("Needs: minor (allowed: minor).");
        assertThat(harness.lines("warn")).containsExactly(
            "Unused <ignore> run.other: no matching change; remove it.",
            "Unused <ignore> run.greeting key default: no matching change; remove it.");
    }

    @Test
    void ignoreCountsWhileTheBaselineIsOlderThanUntil() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "ignores", List.of(new Ignore("run.greeting", null, "Added (#2).", "1.1.0")));

        mojo.execute();

        assertThat(harness.lines("info")).anyMatch(line -> line.endsWith(" - ignored: Added (#2)."));
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void expiredIgnoreDoesNotCountAndWarns() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "ignores", List.of(new Ignore("run.greeting", null, "Added (#2).", "1.0.0"),
            new Ignore("run.name", "default", "Older.", "0.9")));

        mojo.execute();

        assertThat(harness.lines("info")).contains("[minor] param run.greeting: added (new param)")
            .noneMatch(line -> line.contains(" - ignored: "));
        assertThat(harness.lines("warn")).containsExactly(
            "Expired <ignore> run.greeting: baseline 1.0.0 is not older than until 1.0.0; remove it.",
            "Expired <ignore> run.name key default: baseline 1.0.0 is not older than until 0.9; remove it.");
    }

    @Test
    void ignoreWithUntilCountsWithALocalBaseline() throws Exception {
        localBaseline(BREAKING, "minor");
        set(mojo, "ignores", List.of(new Ignore("run.name", "property", "Prefixed (#1).", "0.1.0")));

        mojo.execute();

        assertThat(harness.lines("info")).anyMatch(line -> line.endsWith(" - ignored: Prefixed (#1)."))
            .contains("Needs: minor (allowed: minor).");
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void invalidIgnoreIsAnError() {
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "ignores", List.of(new Ignore("run.name", null, " ")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageContaining("needs a <justification>");
    }

    @Test
    void invalidBehaviorChangeIsAnError() {
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "behaviorChanges", List.of(new BehaviorChange("run.name", null, "major", "Upper case.")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageContaining("needs <since>");
    }

    @Test
    void behaviorChangeCountsWithALocalBaseline() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        set(mojo, "behaviorChanges", List.of(new BehaviorChange("run.name", "1.1.0", "major", "Upper case.")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);
        assertThat(harness.lines("warn")).containsExactly(
            "Baseline version unknown; counting run.name since 1.1.0 (major): Upper case.");
        assertThat(harness.lines("error")).contains("[major] param run.name: behavior changed: Upper case. "
            + "(declared behavior change since 1.1.0)");
    }

    @Test
    void resolvesTheBaselineVersion() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "1.0.0");
        // Already in 1.0.0, so it does not count; the unknown subject only warns.
        set(mojo, "behaviorChanges", List.of(new BehaviorChange("run.name", "1.0.0", "major", "Trims."),
            new BehaviorChange("other", "0.9.0", "patch", "Unknown subject.")));

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0");
        assertThat(harness.lines("info")).contains("Plugin contract compared with 1.0.0: 1 change(s).",
            "Needs: minor (allowed: minor).", "Next version: 1.1.0.");
        assertThat(report("json")).contains("\"nextVersion\": \"1.1.0\"");
        assertThat(harness.lines("warn")).containsExactly(
            "<behaviorChange> of unknown goal or parameter 'other'; use 'plugin', a goal or goal.parameter.");
        assertThat(harness.lines("debug")).anyMatch(line -> line.startsWith("Baseline dev.nichar.it:"))
            .anyMatch(line -> line.startsWith("Already in the baseline: run.name since 1.0.0"));
    }

    /**
     * The embedded contract of the baseline JAR wins over its descriptor, which here has no change at all.
     */
    @Test
    void readsTheEmbeddedContractOfTheBaseline() throws Exception {
        baselineJar = dir.resolve("demo-maven-plugin-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(baselineJar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("META-INF/maven/plugin.xml"));
            zip.write(MojoHarness.DESCRIPTOR.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("META-INF/pinkypromise/plugin-contract.txt"));
            zip.write(("# Embedded\n" + Schema.DESCRIPTOR.format() + COMPATIBLE).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        set(mojo, "baselineVersion", "1.0.0");

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "Baseline contract: META-INF/pinkypromise/plugin-contract.txt in demo-maven-plugin-1.0.0.jar.",
            "Plugin contract compared with 1.0.0: 1 change(s).", "[minor] param run.greeting: added (new param)")
            .noneMatch(line -> line.startsWith("Not comparable"));
        assertThat(report("json")).contains("\"notComparable\": [],");
    }

    /** A baseline release whose {@code run.greeting} is an enum with other constants than the built one. */
    private static final String ENUM_BASELINE = COMPATIBLE + "param run.greeting type=dev.nichar.pinkypromise.contract."
        + "ScoringStrategy required=false property=demo.greeting default=Hello values=AVERAGE,GEOMETRIC\n";

    @Test
    void comparesTheConstantsOfEnumParameters() throws IOException {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);
        set(mojo, "classpathElements", MojoHarness.testClasspath());
        localBaseline(ClassReader.SCHEMA.format() + ENUM_BASELINE, "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);

        assertThat(harness.lines("error")).contains(
            "[major] param run.greeting: values=GEOMETRIC removed (configurations that use the constant fail)",
            MAJOR_VERDICT);
        assertThat(harness.lines("info")).contains("[minor] param run.greeting: values=GATEKEEPER added (new constant)",
            "[minor] param run.greeting: values=WEIGHTED_QUADRATIC added (new constant)")
            .noneMatch(line -> line.startsWith("Not comparable"));
    }

    /** The embedded contract in the build output of the test project. */
    private Path embedded() {
        mojo.project.getBuild().setOutputDirectory(dir.resolve("classes").toString());
        return dir.resolve("classes").resolve(DescriptorReader.EMBEDDED_PATH);
    }

    /** Runs {@code embed} on the test project, as the build does before {@code check}. */
    private Path embed() throws Exception {
        Path embedded = embedded();
        EmbedMojo embed = new MojoHarness().prepare(new EmbedMojo(), dir.resolve("embed-plugin.xml"));
        set(embed, "descriptor", dir.resolve("plugin.xml").toFile());
        set(embed, "outputDirectory", dir.resolve("classes").toFile());
        set(embed, "classpathElements", MojoHarness.testClasspath());
        embed.execute();
        return embedded;
    }

    private static final String MISSING_ENUM = "com.example.MissingStrategy";

    @Test
    void reusesTheContractEmbeddedInThisBuild() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);
        embed();
        // The classes are not read again: without them, the constants could not be compared.
        set(mojo, "classpathElements", List.of());
        localBaseline(ClassReader.SCHEMA.format() + ENUM_BASELINE, "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);

        assertThat(harness.lines("info")).contains("Current contract: META-INF/pinkypromise/plugin-contract.txt, "
            + "embedded in this build.", "[minor] param run.greeting: values=GATEKEEPER added (new constant)");
        assertThat(harness.lines("error")).contains(
            "[major] param run.greeting: values=GEOMETRIC removed (configurations that use the constant fail)");
    }

    @Test
    void embeddedContractGivesTheSameResultAsTheClasses() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);
        Path embedded = embed();
        set(mojo, "classpathElements", MojoHarness.testClasspath());
        set(mojo, "failOnViolation", false);
        localBaseline(ClassReader.SCHEMA.format() + ENUM_BASELINE.replace(" values=AVERAGE,GEOMETRIC", ""), "minor");

        mojo.execute();
        String reused = report("json");
        List<String> reusedLog = harness.lines("info");
        Files.delete(embedded);
        harness.log.clear();
        mojo.execute();

        assertThat(reusedLog).contains("Current contract: META-INF/pinkypromise/plugin-contract.txt, embedded in this "
            + "build.");
        assertThat(harness.lines("info")).noneMatch(line -> line.startsWith("Current contract"));
        assertThat(report("json")).isEqualTo(reused);
        assertThat(reusedLog).filteredOn(line -> !line.startsWith("Current contract"))
            .containsExactlyElementsOf(harness.lines("info"));
    }

    @Test
    void enumTypeThatCannotBeLoadedWarnsOncePerBuild() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR
            .replace("dev.nichar.pinkypromise.contract.ScoringStrategy", MISSING_ENUM));
        embed();
        localBaseline(MojoHarness.CONTRACT.replace("run.greeting type=java.lang.String", "run.greeting type="
            + MISSING_ENUM), "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Plugin contract compared with baseline.txt: 0 change(s).");
        assertThat(harness.lines("warn")).noneMatch(line -> line.startsWith("Cannot load " + MISSING_ENUM));
    }

    private void embeddedContract(String content, long ageMillis) throws IOException {
        Path embedded = embedded();
        Files.createDirectories(embedded.getParent());
        Files.writeString(embedded, content);
        Files.setLastModifiedTime(embedded, FileTime.fromMillis(Files.getLastModifiedTime(dir.resolve("plugin.xml"))
            .toMillis() - ageMillis));
    }

    /** An embedded contract that, if it were read, would remove {@code run.name}. */
    private static final String OTHER_CONTRACT = ClassReader.SCHEMA.format() + "plugin demo-maven-plugin "
        + "goalPrefix=demo\ngoal run\n";

    @Test
    void staleEmbeddedContractIsNotReused() throws Exception {
        embeddedContract(OTHER_CONTRACT, 10_000);
        localBaseline(MojoHarness.CONTRACT, "minor");

        mojo.execute();

        assertThat(harness.lines("info")).noneMatch(line -> line.startsWith("Current contract"))
            .contains("Plugin contract compared with baseline.txt: 0 change(s).");
        assertThat(harness.lines("debug")).anyMatch(line -> line.startsWith("The embedded contract ")
            && line.contains(" is older than "));
    }

    @Test
    void missingEmbeddedContractReadsTheClasses() throws Exception {
        embedded();
        localBaseline(MojoHarness.CONTRACT, "minor");

        mojo.execute();

        assertThat(harness.lines("info")).noneMatch(line -> line.startsWith("Current contract"));
        assertThat(harness.lines("debug")).anyMatch(line -> line.startsWith("No embedded contract at "));
    }

    @Test
    void embeddedContractWithOtherKeysIsNotReused() throws Exception {
        embeddedContract(Schema.DESCRIPTOR.format() + "plugin demo-maven-plugin goalPrefix=demo\ngoal run\n",
            -10_000);
        localBaseline(MojoHarness.CONTRACT, "minor");

        mojo.execute();

        assertThat(harness.lines("info")).noneMatch(line -> line.startsWith("Current contract"))
            .contains("Plugin contract compared with baseline.txt: 0 change(s).");
        assertThat(harness.lines("debug")).anyMatch(line -> line.contains(" has other keys than this version"));
    }

    @Test
    void unreadableEmbeddedContractIsNotReused() throws Exception {
        embeddedContract(ClassReader.SCHEMA.format() + "param\n", -10_000);
        localBaseline(MojoHarness.CONTRACT, "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Plugin contract compared with baseline.txt: 0 change(s).");
        assertThat(harness.lines("debug")).anyMatch(line -> line.startsWith("Cannot read the embedded contract "));
    }

    @Test
    void baselineWithoutConstantsComparesNone() throws Exception {
        Files.writeString(dir.resolve("plugin.xml"), MojoHarness.ENUM_DESCRIPTOR);
        set(mojo, "classpathElements", MojoHarness.testClasspath());
        localBaseline(ENUM_BASELINE.replace(" values=AVERAGE,GEOMETRIC", ""), "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Plugin contract compared with baseline.txt: 0 change(s).",
            "Not comparable with baseline.txt, as only one of the contracts can have them: param key values.");
    }

    /**
     * A baseline that cannot have a key: the key is not compared, but listed once.
     */
    @Test
    void keysTheBaselineCannotHaveAreNotComparable() throws Exception {
        localBaseline("# keys plugin: goalPrefix\n# keys goal:\n# keys param: type required\n"
            + BREAKING.replaceAll(" property=\\S+ default=\\S+", ""), "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Baseline contract: baseline.txt.",
            "Plugin contract compared with baseline.txt: 1 change(s).",
            "Not comparable with baseline.txt, as only one of the contracts can have them: param key property, "
                + "param key default.",
            "[minor] param run.greeting: added (new param)", "Needs: minor (allowed: minor).");
        assertThat(report("md")).contains("Not comparable with baseline.txt");
        assertThat(report("json")).contains("\"notComparable\": [\"param key property\", \"param key default\"],");
    }

    @Test
    void behaviorChangeSinceTheTargetCounts() throws IOException {
        baselineJar = jar();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "behaviorChanges", List.of(new BehaviorChange("plugin", "1.1.0", "major", "Upper case.")));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);
        assertThat(harness.lines("warn")).isEmpty();
    }

    @Test
    void targetVersionSetsTheAllowedLevel() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "targetVersion", "1.0.1");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("Needs a minor release, but the target version allows only patch changes.");
    }

    @Test
    void targetNotHigherThanTheBaselineIsAnError() {
        set(mojo, "baselineVersion", "1.1.0");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class).hasMessage(
            "The target version 1.1.0 is not higher than the baseline 1.1.0; set pinkypromise.targetVersion "
                + "(e.g. 1.2.0) or pinkypromise.allowedLevel");
    }

    @Test
    void unresolvableBaselineIsAnError() {
        set(mojo, "baselineVersion", "0.9.0");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot resolve the baseline dev.nichar.it:demo-maven-plugin:0.9.0. Offline, set "
                + "pinkypromise.baseline");
    }

    @Test
    void allowedLevelAndTargetVersionAreExclusive() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        set(mojo, "targetVersion", "1.2.0");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("Set pinkypromise.allowedLevel or pinkypromise.targetVersion, not both");
    }

    @Test
    void localBaselineNeedsAnAllowedLevel() throws IOException {
        localBaseline(COMPATIBLE, null);

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("With a local pinkypromise.baseline, set pinkypromise.allowedLevel");
    }

    @Test
    void invalidAllowedLevelIsAnError() throws IOException {
        localBaseline(COMPATIBLE, "huge");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageEndingWith("; set pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel");
    }

    @Test
    void unreadableBaselineIsAnError() throws IOException {
        localBaseline("not a contract\n", "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot read the baseline ");
    }

    @Test
    void unwritableReportIsAnError() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        Path file = Files.writeString(dir.resolve("file"), "");
        set(mojo, "outputDirectory", file.toFile());

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot write the report: ");
    }

    @Test
    void missingDescriptorIsAnError() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        Files.delete(dir.resolve("plugin.xml"));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("No plugin descriptor at ")
            .hasMessageEndingWith("; run the goal after the process-classes phase, e.g. mvn verify");
    }

    @Test
    void unparsableDescriptorIsAnError() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        Files.writeString(dir.resolve("plugin.xml"), "<mojos/>");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageContaining("Not a plugin descriptor");
    }

    @Test
    void skipSkips() throws Exception {
        localBaseline(BREAKING, "minor");
        mojo.skip = true;

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Skipped.");
    }

    @Test
    void otherPackagingIsSkipped() throws Exception {
        localBaseline(BREAKING, "minor");
        mojo.project = MojoHarness.project("jar");

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Skipped: not a Maven plugin (packaging jar).");
    }

    @Test
    void rangeSelectsTheHighestReleaseBelowTheTarget() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("0.9.0", "1.0.0", "1.0.1-rc1", "1.1.0-SNAPSHOT", "1.1.0");
        set(mojo, "baselineVersion", " [0,) ");

        mojo.execute();

        assertThat(range.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:[0,)");
        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0");
        assertThat(harness.lines("info")).contains("Baseline: 1.0.0, the highest release in [0,).",
            "Plugin contract compared with 1.0.0: 1 change(s).", "Needs: minor (allowed: minor).");
    }

    @Test
    void rangeSkipsPreReleasesByMavenOrdering() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("0.9.0", "1.0.0.Final", "1.0.1.CR1", "1.0.2.M1");
        set(mojo, "baselineVersion", "[0,)");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0.Final");
        assertThat(harness.lines("info")).contains("Baseline: 1.0.0.Final, the highest release in [0,).");
    }

    @Test
    void preReleasePatternAloneDecides() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("0.9.0", "1.0.0.CR1", "1.0.1-internal");
        set(mojo, "baselineVersion", "[0,)");
        set(mojo, "preReleasePattern", " .*-internal ");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0.CR1");
    }

    @Test
    void dottedQualifierBelowTheTargetIsKept() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.0.1.CR1", "1.0.1", "1.0.1.sp1");
        set(mojo, "baselineVersion", "[0,)");
        set(mojo, "targetVersion", "1.0.1");
        set(mojo, "preReleasePattern", ".*-SNAPSHOT");
        set(mojo, "failOnViolation", false);

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.1.CR1");
        assertThat(harness.lines("info")).contains("Baseline: 1.0.1.CR1, the highest release in [0,).");
    }

    @Test
    void invalidPreReleasePatternFails() {
        rangeVersions = List.of("1.0.0");
        set(mojo, "baselineVersion", "[0,)");
        set(mojo, "preReleasePattern", "(");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("pinkypromise.preReleasePattern is not a valid regular expression: ");
    }

    @Test
    void rangeWithAnAllowedLevelAndASnapshotIsNotLimited() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.1.0");
        mojo.project.setVersion("0.0.0-SNAPSHOT");
        set(mojo, "baselineVersion", "[1.0,)");
        set(mojo, "allowedLevel", "minor");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.1.0");
    }

    @Test
    void rangeWithAnAllowedLevelSkipsTheReleasedProjectVersion() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.1.0");
        set(mojo, "baselineVersion", "[1.0,)");
        set(mojo, "allowedLevel", "minor");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0");
        assertThat(harness.lines("info")).contains("Baseline: 1.0.0, the highest release in [1.0,).");
    }

    @Test
    void rangeWithATargetVersionSkipsItWithASnapshot() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.1.0", "1.2.0");
        mojo.project.setVersion("0.0.0-SNAPSHOT");
        set(mojo, "baselineVersion", "[1.0,)");
        set(mojo, "targetVersion", "1.1.0");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0");
        assertThat(harness.lines("info")).contains("Needs: minor (allowed: minor).");
    }

    @Test
    void rangeWithoutReleaseSkips() throws Exception {
        rangeVersions = List.of("1.0.0-SNAPSHOT");
        set(mojo, "baselineVersion", "(0.9,1.1)");

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "No release in (0.9,1.1): nothing to compare before the first release of the line.");
        assertThat(resolved.get()).isNull();
        assertThat(dir.resolve("out")).doesNotExist();
    }

    private void pullRequest(String base) {
        set(mojo, "ci", "GitHub");
        environment.put("GITHUB_EVENT_NAME", "pull_request");
        environment.put("GITHUB_BASE_REF", base);
    }

    @Test
    void githubDerivesTheLineAndPatchOnAReleaseBranch() throws IOException {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.0.1");
        pullRequest("release/1.0.x");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);

        assertThat(range.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:[1.0,1.1)");
        assertThat(harness.lines("info")).contains(
            "Branch rules: base branch release/1.0.x (GITHUB_BASE_REF) matches the rule release/{X}.{Y}.x: baseline "
                + "[1.0,1.1), allowed level patch.",
            "Baseline: 1.0.1, the highest release in [1.0,1.1).");
        assertThat(harness.lines("error")).contains("Needs a minor release, but the target version allows only patch "
            + "changes.");
    }

    @Test
    void githubDerivesMinorOnTheDefaultBranch() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0");
        pullRequest("master");

        mojo.execute();

        assertThat(range.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:[0,)");
        assertThat(harness.lines("info")).contains(
            "Branch rules: base branch master (GITHUB_BASE_REF) matches the rule *: baseline [0,), allowed level minor.",
            "Needs: minor (allowed: minor).");
        assertThat(harness.lines("warn"))
            .contains("Branch rules: GITHUB_EVENT_PATH is not set, so the milestone is not read.");
    }

    @Test
    void baseBranchUsesTheConfiguredRules() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0");
        set(mojo, "baseBranch", "support/1.x");
        set(mojo, "milestone", "2.0.0");
        set(mojo, "branchRules", List.of(new BranchRule("support/{X}.x", "[{X},{X+1})", "patch", null),
            new BranchRule("develop", "[0,)", "minor", "\\d+\\.0\\.0")));
        set(mojo, "failOnViolation", false);

        mojo.execute();

        assertThat(range.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:[1,2)");
        assertThat(harness.lines("info")).contains("Branch rules: base branch support/1.x (pinkypromise.baseBranch) "
            + "matches the rule support/{X}.x: baseline [1,2), allowed level patch.");
    }

    @Test
    void explicitMilestoneAllowsMajor() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0");
        set(mojo, "baseBranch", "master");
        set(mojo, "milestone", "2.0.0");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Branch rules: base branch master (pinkypromise.baseBranch) matches "
            + "the rule *, milestone 2.0.0 (pinkypromise.milestone) matching \\d+\\.0\\.0: baseline [0,), allowed level major.",
            "Needs: minor (allowed: major).");
    }

    @Test
    void baseBranchWithoutAMatchingRuleDerivesNothing() throws Exception {
        set(mojo, "baseBranch", "main");
        set(mojo, "branchRules", List.of(new BranchRule("develop", "[0,)", "minor", null)));

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "Branch rules: base branch main (pinkypromise.baseBranch) matches no rule, nothing derived.",
            "No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range such as [0,), or pinkypromise.baseline to a local file.");
    }

    private static List<BranchRule> skippingDependabot() {
        BranchRule dependabot = new BranchRule("dependabot/*", null, null, null);
        dependabot.setSkip(true);
        return List.of(dependabot, new BranchRule("*", "[0,)", "minor", null));
    }

    @Test
    void skippingBranchRuleSkipsTheCheck() throws Exception {
        pullRequest("dependabot/maven/foo");
        set(mojo, "branchRules", skippingDependabot());
        set(mojo, "allowedLevel", "patch");

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "Skipped: the branch rule 'dependabot/*' matches the base branch dependabot/maven/foo (GITHUB_BASE_REF).");
        assertThat(range.get()).isNull();
        assertThat(dir.resolve("out")).doesNotExist();
    }

    private static List<BranchRule> skippingDependabotPullRequests() {
        BranchRule dependabot = new BranchRule("*", null, null, null);
        dependabot.setSourceBranch("dependabot/*");
        dependabot.setSkip(true);
        return List.of(dependabot, new BranchRule("*", "[0,)", "minor", null));
    }

    @Test
    void sourceBranchRuleSkipsPullRequestsFromTheCi() throws Exception {
        pullRequest("master");
        environment.put("GITHUB_HEAD_REF", "dependabot/maven/foo");
        set(mojo, "branchRules", skippingDependabotPullRequests());

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Skipped: the branch rule '* from dependabot/*' matches the "
            + "base branch master (GITHUB_BASE_REF) with source branch dependabot/maven/foo (GITHUB_HEAD_REF).");
        assertThat(range.get()).isNull();
    }

    @Test
    void pullRequestFromAnotherSourceBranchIsChecked() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0");
        pullRequest("master");
        environment.put("GITHUB_HEAD_REF", "feature/foo");
        set(mojo, "branchRules", skippingDependabotPullRequests());

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "Branch rules: base branch master (GITHUB_BASE_REF) matches the rule "
                + "*: baseline [0,), allowed level minor.", "Needs: minor (allowed: minor).");
    }

    @Test
    void explicitSourceBranchMatchesTheRules() throws Exception {
        set(mojo, "baseBranch", "master");
        set(mojo, "sourceBranch", "dependabot/maven/foo");
        set(mojo, "branchRules", skippingDependabotPullRequests());

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly("Skipped: the branch rule '* from dependabot/*' matches the "
            + "base branch master (pinkypromise.baseBranch) with source branch dependabot/maven/foo "
            + "(pinkypromise.sourceBranch).");
    }

    @Test
    void explicitBaselineWinsOverASkippingBranchRule() throws Exception {
        baselineJar = jar();
        set(mojo, "baseBranch", "dependabot/maven/foo");
        set(mojo, "branchRules", skippingDependabot());
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "targetVersion", "1.1.0");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Branch rules: the branch rule 'dependabot/*' matches the base "
            + "branch dependabot/maven/foo (pinkypromise.baseBranch), but pinkypromise.baselineVersion is set, so the "
            + "check runs.", "Needs: minor (allowed: minor).");
    }

    @Test
    void explicitVersionsWinOverTheBranchRules() throws Exception {
        baselineJar = jar();
        pullRequest("release/1.0.x");
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "targetVersion", "1.1.0");

        mojo.execute();

        assertThat(range.get()).isNull();
        assertThat(harness.lines("info")).contains(
            "Branch rules: pinkypromise.baselineVersion is set, it wins over the derived baseline.",
            "Branch rules: pinkypromise.targetVersion is set, it wins over the derived allowed level.",
            "Needs: minor (allowed: minor).");
    }

    @Test
    void explicitBaselineAndLevelWinOverTheBranchRules() throws Exception {
        localBaseline(COMPATIBLE, "minor");
        pullRequest("release/1.0.x");

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "Branch rules: pinkypromise.baseline is set, it wins over the derived baseline.",
            "Branch rules: pinkypromise.allowedLevel is set, it wins over the derived allowed level.",
            "Needs: minor (allowed: minor).");
    }

    private static final String INITIAL_DEVELOPMENT = "Baseline 0.3.1 is in initial development (0.y.z): major "
        + "changes are allowed (pinkypromise.zeroMajorAllowsBreaking).";

    @Test
    void minorStepInInitialDevelopmentAllowsMajor() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "0.3.1");
        set(mojo, "targetVersion", "0.4.0");

        mojo.execute();

        assertThat(harness.lines("info")).containsOnlyOnce(INITIAL_DEVELOPMENT)
            .contains("Needs: minor (allowed: major).", "Next version: 0.4.0.");
    }

    @Test
    void patchStepInInitialDevelopmentAllowsMinor() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "0.3.1");
        set(mojo, "targetVersion", "0.3.2");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Baseline 0.3.1 is in initial development (0.y.z): minor changes "
            + "are allowed (pinkypromise.zeroMajorAllowsBreaking).", "Needs: minor (allowed: minor).");
    }

    @Test
    void withoutZeroMajorAllowsBreakingInitialDevelopmentFollowsSemVer() throws IOException {
        baselineJar = jar();
        set(mojo, "baselineVersion", "0.3.1");
        set(mojo, "targetVersion", "0.3.2");
        set(mojo, "zeroMajorAllowsBreaking", false);

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("Needs a minor release, but the target version allows only patch changes.");
        assertThat(harness.lines("info")).noneMatch(line -> line.contains("initial development"));
    }

    @Test
    void withoutZeroMajorAllowsBreakingTheBranchRuleLevelIsKept() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("0.3.1");
        set(mojo, "baseBranch", "master");
        set(mojo, "zeroMajorAllowsBreaking", false);

        mojo.execute();

        assertThat(harness.lines("info")).contains("Needs: minor (allowed: minor).")
            .noneMatch(line -> line.contains("initial development"));
    }

    @Test
    void branchRuleMinorInInitialDevelopmentAllowsMajor() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("0.3.1");
        pullRequest("master");

        mojo.execute();

        assertThat(harness.lines("info")).contains(
            "Branch rules: base branch master (GITHUB_BASE_REF) matches the rule *: baseline [0,), allowed level minor.",
            "Baseline: 0.3.1, the highest release in [0,).", "Needs: minor (allowed: major).")
            .containsOnlyOnce(INITIAL_DEVELOPMENT);
    }

    @Test
    void branchRulePatchInInitialDevelopmentStaysPatch() throws IOException {
        baselineJar = jar();
        rangeVersions = List.of("0.3.0", "0.3.1");
        pullRequest("release/0.3.x");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class)
            .hasMessageContaining("Needs a minor release, but the target version allows only patch changes.");
        assertThat(harness.lines("info")).noneMatch(line -> line.contains("initial development"));
    }

    @Test
    void explicitAllowedLevelIsKeptInInitialDevelopment() throws Exception {
        baselineJar = jar();
        set(mojo, "baselineVersion", "0.3.1");
        set(mojo, "allowedLevel", "minor");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Needs: minor (allowed: minor).")
            .noneMatch(line -> line.contains("initial development"));
    }

    @Test
    void localBaselineWithABranchRuleLevelIsNotInInitialDevelopment() throws Exception {
        localBaseline(COMPATIBLE, null);
        pullRequest("master");

        mojo.execute();

        // The version of a local baseline is unknown, so there is no next version either.
        assertThat(harness.lines("info")).contains("Needs: minor (allowed: minor).")
            .noneMatch(line -> line.contains("initial development"))
            .noneMatch(line -> line.startsWith("Next version"));
        assertThat(report("json")).doesNotContain("nextVersion");
    }

    @Test
    void githubDerivesNothingOnATagPush() throws Exception {
        set(mojo, "ci", "github");
        environment.put("GITHUB_EVENT_NAME", "push");
        environment.put("GITHUB_REF_TYPE", "tag");
        environment.put("GITHUB_REF_NAME", "v1.0.0");

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "Branch rules: GitHub push of the tag v1.0.0, nothing derived.",
            "No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range such as [0,), or pinkypromise.baseline to a local file.");
    }

    @Test
    void withoutBaseBranchAndCiNothingIsDerived() throws Exception {
        // The CI's environment is not read without pinkypromise.ci, as before the branch rules.
        environment.put("GITHUB_ACTIONS", "true");
        environment.put("GITHUB_EVENT_NAME", "push");
        environment.put("GITHUB_REF_NAME", "release/1.0.x");
        set(mojo, "milestone", "2.0.0");

        mojo.execute();

        assertThat(harness.lines("info")).containsExactly(
            "No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range such as [0,), or pinkypromise.baseline to a local file.");
    }

    @Test
    void unknownCiIsAnError() {
        set(mojo, "ci", "travis");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("Unknown pinkypromise.ci 'travis'; use auto, github, gitlab, bitbucket, azure, jenkins");
    }

    @Test
    void invalidBranchRuleIsAnErrorEvenWithoutBaseBranch() {
        set(mojo, "branchRules", List.of(new BranchRule("release/{X}.x", "[{X}.{Y},)", "patch", null)));

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessage("The <branchRule> of the branch 'release/{X}.x' uses {Y} in its <baseline>, but its <branch> "
                + "has no {Y}");
    }

    @Test
    void rangeWithOnlyNewerReleasesIsAnError() {
        rangeVersions = List.of("1.1.0", "1.2.0");
        set(mojo, "baselineVersion", "[1.1,)");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class).hasMessage(
            "No release in [1.1,) is lower than the target version 1.1.0; is 1.1.0 released already? Raise the "
                + "project version, or set pinkypromise.baselineVersion to a lower release");
    }

    @Test
    void rangeWithOnlyNewerReleasesThanTheTargetVersionIsAnError() {
        rangeVersions = List.of("1.1.0", "1.2.0");
        set(mojo, "baselineVersion", "[1.1,)");
        set(mojo, "targetVersion", "1.1.0");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class).hasMessage(
            "No release in [1.1,) is lower than the target version 1.1.0; is 1.1.0 released already? Raise "
                + "pinkypromise.targetVersion, or set pinkypromise.baselineVersion to a lower release");
    }

    @Test
    void rangeWithOnlyNewerReleasesThanASnapshotIsAnError() {
        rangeVersions = List.of("1.1.0", "1.2.0");
        mojo.project.setVersion("0.0.0-SNAPSHOT");
        set(mojo, "baselineVersion", "[1.1,)");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class).hasMessage(
            "No release in [1.1,) is lower than the target version 0.0.0-SNAPSHOT; set pinkypromise.targetVersion "
                + "(e.g. 1.2.0) or pinkypromise.allowedLevel");
    }

    @Test
    void branchRulesSkipTheReleasedProjectVersion() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.1.0");
        pullRequest("master");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.0.0");
        assertThat(harness.lines("info")).contains("Baseline: 1.0.0, the highest release in [0,).",
            "Plugin contract compared with 1.0.0: 1 change(s).", "Needs: minor (allowed: minor).");
    }

    @Test
    void branchRulesWithASnapshotKeepTheHighestRelease() throws Exception {
        baselineJar = jar();
        rangeVersions = List.of("1.0.0", "1.1.0");
        mojo.project.setVersion("0.0.0-SNAPSHOT");
        pullRequest("master");

        mojo.execute();

        assertThat(resolved.get().getArtifact()).hasToString("dev.nichar.it:demo-maven-plugin:jar:1.1.0");
        assertThat(harness.lines("info")).contains("Baseline: 1.1.0, the highest release in [0,).");
    }

    @Test
    void unresolvableRangeIsAnError() {
        rangeVersions = null;
        set(mojo, "baselineVersion", "[1.0,)");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot resolve the versions dev.nichar.it:demo-maven-plugin:[1.0,): ");
    }

    @Test
    void rangeWithALocalBaselineIsAnError() throws IOException {
        localBaseline(COMPATIBLE, "minor");
        set(mojo, "baselineVersion", "[1.0,)");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class).hasMessage(
            "pinkypromise.baselineVersion [1.0,) is a range; with a local pinkypromise.baseline, set the exact version "
                + "or none");
    }

    @Test
    void summaryIsAppendedOnGitHubActions() throws Exception {
        localBaseline(COMPATIBLE, "minor");
        Path summary = Files.writeString(dir.resolve("summary.md"), "# Earlier step\n");
        environment.put("GITHUB_STEP_SUMMARY", summary.toString());

        mojo.execute();

        assertThat(Files.readString(summary)).startsWith("# Earlier step\n## Plugin contract\n")
            .contains("| minor | `param run.greeting: added` |");
    }

    @Test
    void summaryCanBeTurnedOff() throws Exception {
        localBaseline(COMPATIBLE, "minor");
        Path summary = Files.writeString(dir.resolve("summary.md"), "");
        environment.put("GITHUB_STEP_SUMMARY", summary.toString());
        set(mojo, "githubSummary", false);

        mojo.execute();

        assertThat(summary).isEmptyFile();
    }

    @Test
    void violationIsAnnotatedAtItsContractLine() throws IOException {
        localBaseline(BREAKING, "minor");
        Path contract = Files.writeString(Files.createDirectories(dir.resolve("src/main/contract"))
            .resolve("plugin-contract.txt"), "# Header\n"
                + MojoHarness.CONTRACT);
        set(mojo, "contractFile", contract.toFile());
        environment.put("GITHUB_ACTIONS", "true");
        environment.put("GITHUB_WORKSPACE", dir.toString());

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);

        assertThat(console()).containsExactly(
            "::error title=Plugin contract::" + MAJOR_VERDICT,
            "::error file=src/main/contract/plugin-contract.txt,line=5,title=Plugin contract (major)::param run.name: "
                + "property changed from name to demo.name (builds that set -Dname are silently ignored)");
    }

    @Test
    void violationIsAWarningWithoutFailOnViolation() throws Exception {
        localBaseline(BREAKING, "minor");
        set(mojo, "failOnViolation", false);
        set(mojo, "githubAnnotations", true);

        mojo.execute();

        // No GITHUB_WORKSPACE, so no file.
        assertThat(console()).containsExactly(
            "::warning title=Plugin contract::" + MAJOR_VERDICT,
            "::warning title=Plugin contract (major)::param run.name: property changed from name to demo.name "
                + "(builds that set -Dname are silently ignored)");
    }

    @Test
    void annotationWithoutTheEntryInTheContractFileHasNoFile() throws Exception {
        localBaseline(BREAKING, "minor");
        Path contract = Files.writeString(dir.resolve("plugin-contract.txt"), "plugin demo-maven-plugin\n");
        set(mojo, "contractFile", contract.toFile());
        set(mojo, "failOnViolation", false);
        environment.put("GITHUB_ACTIONS", "true");
        environment.put("GITHUB_WORKSPACE", dir.toString());

        mojo.execute();

        assertThat(console()).hasSize(2).last().asString().startsWith("::warning title=Plugin contract (major)::");
    }

    @Test
    void contractFileOutsideTheWorkspaceIsNotAnnotated() throws Exception {
        localBaseline(BREAKING, "minor");
        Path contract = Files.writeString(dir.resolve("plugin-contract.txt"), MojoHarness.CONTRACT);
        set(mojo, "contractFile", contract.toFile());
        set(mojo, "failOnViolation", false);
        environment.put("GITHUB_ACTIONS", "true");
        environment.put("GITHUB_WORKSPACE", dir.resolve("elsewhere").toString());

        mojo.execute();

        assertThat(console()).hasSize(2).allMatch(line -> !line.contains("file="));
    }

    @Test
    void unreadableContractFileIsNotAnnotated() throws Exception {
        localBaseline(BREAKING, "minor");
        Path contract = Files.write(dir.resolve("plugin-contract.txt"), new byte[] {
            (byte) 0xFF, (byte) 0xFE });
        set(mojo, "contractFile", contract.toFile());
        set(mojo, "failOnViolation", false);
        environment.put("GITHUB_ACTIONS", "true");
        environment.put("GITHUB_WORKSPACE", dir.toString());

        mojo.execute();

        assertThat(console()).hasSize(2).allMatch(line -> !line.contains("file="));
        assertThat(harness.lines("debug")).anyMatch(line -> line.contains(" for the annotations: "));
    }

    @Test
    void annotationsNeedGitHubActionsOrTheParameter() throws Exception {
        localBaseline(BREAKING, "minor");
        set(mojo, "failOnViolation", false);

        mojo.execute();
        environment.put("GITHUB_ACTIONS", "true");
        set(mojo, "githubAnnotations", false);
        mojo.execute();

        assertThat(console()).isEmpty();
    }

    @Test
    void compatibleChangeIsNotAnnotated() throws Exception {
        localBaseline(COMPATIBLE, "minor");
        environment.put("GITHUB_ACTIONS", "true");

        mojo.execute();

        assertThat(console()).isEmpty();
    }

    /** A release 1.0.0 JAR with the current descriptor and the extra sections {@code pattern} and {@code cli}. */
    private Path jarWithSections() throws IOException {
        Path jar = dir.resolve("demo-maven-plugin-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("META-INF/maven/plugin.xml"));
            zip.write(MojoHarness.DESCRIPTOR.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("META-INF/pinkypromise/extra/pattern.txt"));
            zip.write("pattern \"AWS Access Key\" risk=90\npattern JWT risk=80\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("META-INF/pinkypromise/extra/cli.txt"));
            zip.write("cli --threads\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return jar;
    }

    @Test
    void comparesTheExtraSectionsWithTheBaselineJar() throws Exception {
        Path sections = Files.createDirectories(dir.resolve("classes/META-INF/pinkypromise/extra"));
        Files.writeString(sections.resolve("pattern.txt"), "pattern JWT risk=80\npattern \"Groq API Key\"\n");
        Files.writeString(sections.resolve("report-field.txt"), "report-field finalSeverity\n");
        set(mojo, "sectionsDirectory", sections.toFile());
        baselineJar = jarWithSections();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "targetVersion", "1.1.0");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoFailureException.class);

        assertThat(harness.lines("info")).contains("Extra sections compared: pattern.",
            "Plugin contract compared with 1.0.0: 2 change(s).",
            "[minor] pattern Groq API Key: added (new pattern)",
            "Not comparable with 1.0.0, as only one of the contracts can have them: section report-field, "
                + "section cli.");
        assertThat(harness.lines("error")).contains(
            "[major] pattern AWS Access Key: removed (removed; users that rely on it break)", MAJOR_VERDICT);
        assertThat(harness.lines("warn")).contains("Extra section cli of the baseline is not in " + sections
            + ", so it is not compared. Did the build skip the step that writes it (e.g. -DskipTests)?");
        assertThat(report("json")).contains("\"kind\": \"pattern\", \"name\": \"AWS Access Key\", \"key\": null, "
            + "\"old\": \"pattern \\\"AWS Access Key\\\" risk=90\", \"new\": null, \"level\": \"major\"");
        assertThat(report("md")).contains("| major | `pattern AWS Access Key: removed` |");
    }

    @Test
    void withoutSectionsDirectoryNoSectionIsCompared() throws Exception {
        set(mojo, "sectionsDirectory", dir.resolve("missing").toFile());
        baselineJar = jarWithSections();
        set(mojo, "baselineVersion", "1.0.0");
        set(mojo, "targetVersion", "1.1.0");

        mojo.execute();

        assertThat(harness.lines("info")).contains("Plugin contract compared with 1.0.0: 0 change(s).")
            .noneMatch(line -> line.startsWith("Extra sections compared"));
        assertThat(harness.lines("warn")).anyMatch(line -> line.startsWith("Extra section cli of the baseline"))
            .anyMatch(line -> line.startsWith("Extra section pattern of the baseline"));
    }

    @Test
    void invalidSectionIsAnError() throws IOException {
        Path sections = Files.createDirectories(dir.resolve("extra"));
        Files.writeString(sections.resolve("pattern.txt"), "cli --threads\n");
        set(mojo, "sectionsDirectory", sections.toFile());
        localBaseline(COMPATIBLE, "minor");

        assertThatThrownBy(mojo::execute).isInstanceOf(MojoExecutionException.class)
            .hasMessageStartingWith("Cannot read the extra sections in " + sections + ": Invalid section pattern.txt: "
                + "Line 1: expected the section name 'pattern'");
    }
}
