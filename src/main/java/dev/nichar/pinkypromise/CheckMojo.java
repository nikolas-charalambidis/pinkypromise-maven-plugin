/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.ContractComparator;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.compare.Versions;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import dev.nichar.pinkypromise.policy.GitHubPolicy;
import dev.nichar.pinkypromise.report.Report;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.inject.Inject;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.VersionRangeRequest;
import org.eclipse.aether.resolution.VersionRangeResolutionException;
import org.eclipse.aether.version.Version;

/**
 * Compares the contract of the built plugin with the baseline release and fails when the change needs a higher SemVer
 * level than the target version allows.
 *
 * <p>
 * The allowed level comes from {@code allowedLevel} when set, otherwise from the step between {@code baselineVersion}
 * and {@code targetVersion} (the project version when not set). With {@code policy=github}, a pull request on GitHub
 * Actions derives the baseline range and the allowed level from its base branch. Without a baseline, or with a range
 * that has no release yet, the goal does nothing.
 * </p>
 */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true, requiresDependencyResolution = ResolutionScope.RUNTIME)
public class CheckMojo extends AbstractContractFileMojo {

    /** Environment variable of the GitHub Actions job summary file. */
    private static final String GITHUB_STEP_SUMMARY = "GITHUB_STEP_SUMMARY";

    /** Environment variable that GitHub Actions sets to {@code true}. */
    private static final String GITHUB_ACTIONS = "GITHUB_ACTIONS";

    /** Environment variable of the GitHub Actions workspace, the checkout that annotation paths are relative to. */
    private static final String GITHUB_WORKSPACE = "GITHUB_WORKSPACE";

    /** The value of {@code policy} that derives the baseline and the allowed level on GitHub Actions. */
    private static final String GITHUB_POLICY = "github";

    /** The title of the GitHub annotations. */
    private static final String ANNOTATION_TITLE = "Plugin contract";

    /** The build session, for the repository session. */
    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    private MavenSession session;

    /**
     * The project's classes and runtime dependencies, to read the constants of enum parameters, which a baseline's
     * embedded contract carries.
     */
    @Parameter(defaultValue = "${project.runtimeClasspathElements}", readonly = true, required = true)
    private List<String> classpathElements = List.of();

    /**
     * The released version to compare with, resolved as {@code groupId:artifactId:jar:version} from the repositories.
     * A version range such as {@code [1.1,1.2)} or {@code [0,)} selects the highest release in it: versions with a
     * qualifier ({@code -SNAPSHOT}, {@code -rc1}) are left out, and so are versions not lower than the target version
     * when the allowed level comes from it. An empty range, e.g. before the first release of a line, skips the check.
     */
    @Parameter(property = "pinkypromise.baselineVersion")
    private String baselineVersion;

    /**
     * A local baseline instead of a resolved one: a plugin JAR, a {@code plugin.xml}, or a contract file written by
     * {@code pinkypromise:dump}. Useful offline.
     */
    @Parameter(property = "pinkypromise.baseline")
    private File baseline;

    /**
     * The version being released, e.g. {@code 1.1.2}. Defaults to the project version; set it when the project version
     * is a CI-friendly placeholder such as {@code 0.0.0-SNAPSHOT}.
     */
    @Parameter(property = "pinkypromise.targetVersion")
    private String targetVersion;

    /**
     * The highest allowed level ({@code patch}, {@code minor} or {@code major}), instead of deriving it from the
     * versions. E.g. {@code patch} on a {@code release/X.Y.x} branch.
     */
    @Parameter(property = "pinkypromise.allowedLevel")
    private String allowedLevel;

    /**
     * Derives {@code baselineVersion} and {@code allowedLevel} from the CI when they are not set. {@code github}: on a
     * GitHub Actions pull request, a base branch matching {@code releaseBranch} gives the range {@code [X.Y,X.(Y+1))}
     * and {@code patch}, any other base branch {@code [0,)} and {@code minor}, or {@code major} with a milestone
     * {@code X.0.0}. On any other event nothing is derived.
     */
    @Parameter(property = "pinkypromise.policy")
    private String policy;

    /**
     * The release branches of {@code policy=github}: {@code X} stands for the major and {@code Y} for the minor
     * version; every other character is literal.
     */
    @Parameter(property = "pinkypromise.releaseBranch", defaultValue = GitHubPolicy.DEFAULT_RELEASE_BRANCH)
    private String releaseBranch = GitHubPolicy.DEFAULT_RELEASE_BRANCH;

    /** Accepted changes, each with a mandatory justification. They are reported but do not count. */
    @Parameter
    private List<Ignore> ignores = new ArrayList<>();

    /**
     * Behavior changes the descriptor cannot show: a goal or parameter that behaves differently while its declaration
     * stays the same. Each counts while the baseline is older than its {@code since} version.
     */
    @Parameter
    private List<BehaviorChange> behaviorChanges = new ArrayList<>();

    /** Fails the build when the change needs more than allowed; otherwise only warns. */
    @Parameter(property = "pinkypromise.failOnViolation", defaultValue = "true")
    private boolean failOnViolation;

    /** Where {@code pinkypromise-report.md} and {@code pinkypromise-report.json} are written. */
    @Parameter(property = "pinkypromise.outputDirectory", defaultValue = "${project.build.directory}")
    private File outputDirectory;

    /** Appends the Markdown report to {@code $GITHUB_STEP_SUMMARY} when that variable is set. */
    @Parameter(property = "pinkypromise.githubSummary", defaultValue = "true")
    private boolean githubSummary;

    /**
     * Prints a GitHub Actions annotation (an error, or a warning without {@code failOnViolation}) for the verdict and
     * for each change that needs more than allowed, at its line of the contract file when the line is there. Not set:
     * only when {@code GITHUB_ACTIONS} is {@code true}.
     */
    @Parameter(property = "pinkypromise.githubAnnotations")
    private Boolean githubAnnotations;

    /** Reads an environment variable; replaced in tests. */
    UnaryOperator<String> environment = System::getenv;

    /**
     * Where the annotations are printed, or {@code null} for the process's standard output itself: GitHub Actions only
     * reads workflow commands at the start of a line, but the Maven log adds a level prefix, and Maven 4 also routes
     * {@code System.out} of plugins through its log ({@code [INFO] [stdout] ...}). Replaced in tests.
     */
    PrintStream console;

    /** The Maven resolver, which resolves the baseline JAR; the API is the same on Maven 3.6.3 to 4. */
    private final RepositorySystem repositorySystem;

    /**
     * Creates the Mojo.
     *
     * @param repositorySystem the Maven resolver
     */
    @Inject
    public CheckMojo(RepositorySystem repositorySystem) {
        this.repositorySystem = repositorySystem;
    }

    @Override
    protected void run() throws MojoExecutionException, MojoFailureException {
        applyPolicy();
        if (isBlank(baselineVersion) && baseline == null) {
            getLog().info("No baseline set, check skipped: set pinkypromise.baselineVersion to a release or a range "
                + "such as [0,), or pinkypromise.baseline to a local file.");
            return;
        }
        try {
            ignores.forEach(Ignore::validate);
            behaviorChanges.forEach(BehaviorChange::validate);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        String version = baselineVersion();
        if (version == null && baseline == null) {
            getLog().info("No release in " + baselineVersion.strip() + ": nothing to compare before the first release "
                + "of the line.");
            return;
        }
        Level allowed = allowed(version);
        Contract old = baselineContract(version);
        Contract current = currentContract(classpathElements);
        List<Change> changes = new ArrayList<>(ContractComparator.compare(old, current, ignores));
        warnUnusedIgnores(changes);
        changes.addAll(declaredChanges(old, current, version));

        String label = version != null ? version : baseline.getName();
        Report report = new Report(label, changes, allowed, ContractComparator.notComparable(old, current));
        log(report);
        write(report);
        annotate(report);

        if (report.violated()) {
            String message = "Plugin contract: " + report.verdict()
                + " Revert the change, raise the target version, or add an <ignore> with a justification.";
            if (failOnViolation) {
                throw new MojoFailureException(message);
            }
            getLog().warn(message);
        }
    }

    /**
     * Sets {@code baselineVersion} and {@code allowedLevel} from the policy, unless they are set explicitly.
     */
    private void applyPolicy() throws MojoExecutionException {
        if (isBlank(policy)) {
            return;
        }
        if (!GITHUB_POLICY.equals(policy.strip().toLowerCase(Locale.ROOT))) {
            throw new MojoExecutionException("Unknown pinkypromise.policy '" + policy + "'; use " + GITHUB_POLICY);
        }
        GitHubPolicy.Derivation derivation;
        try {
            derivation = new GitHubPolicy(releaseBranch).derive(environment, getLog()::warn);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        getLog().info(derivation.summary());
        if (!derivation.derived()) {
            return;
        }
        String explicitBaseline = baseline != null ? "pinkypromise.baseline"
            : isBlank(baselineVersion) ? null : "pinkypromise.baselineVersion";
        if (explicitBaseline == null) {
            baselineVersion = derivation.baselineVersion();
        } else {
            getLog().info("GitHub policy: " + explicitBaseline + " is set, it wins over the derived baseline.");
        }
        String explicitLevel = !isBlank(allowedLevel) ? "pinkypromise.allowedLevel"
            : isBlank(targetVersion) ? null : "pinkypromise.targetVersion";
        if (explicitLevel == null) {
            allowedLevel = derivation.allowedLevel().label();
        } else {
            getLog().info("GitHub policy: " + explicitLevel + " is set, it wins over the derived allowed level.");
        }
    }

    /**
     * Returns the baseline version: {@code baselineVersion} itself, or the highest release in it when it is a range.
     *
     * @return the version, or {@code null} when not set or when the range has no release
     */
    private String baselineVersion() throws MojoExecutionException {
        if (isBlank(baselineVersion)) {
            return null;
        }
        String version = baselineVersion.strip();
        if (!isRange(version)) {
            return version;
        }
        if (baseline != null) {
            throw new MojoExecutionException("pinkypromise.baselineVersion " + version + " is a range; with a local "
                + "pinkypromise.baseline, set the exact version or none");
        }
        return highestRelease(version);
    }

    private String highestRelease(String range) throws MojoExecutionException {
        String coordinates = project.getGroupId() + ":" + project.getArtifactId() + ":" + range;
        List<Version> versions;
        try {
            VersionRangeRequest request = new VersionRangeRequest(new DefaultArtifact(project.getGroupId(),
                project.getArtifactId(), "jar", range), repositories(), null);
            versions = repositorySystem.resolveVersionRange(session.getRepositorySession(), request).getVersions();
        } catch (VersionRangeResolutionException e) {
            throw new MojoExecutionException("Cannot resolve the versions " + coordinates + ": " + e.getMessage(), e);
        }
        String target = isBlank(allowedLevel) ? target() : null;
        boolean lowerThanTargetOnly = false;
        for (int i = versions.size() - 1; i >= 0; i--) {
            String candidate = versions.get(i).toString();
            if (candidate.contains("-")) {
                continue;
            }
            if (target != null && Versions.compare(candidate, target) >= 0) {
                lowerThanTargetOnly = true;
                continue;
            }
            getLog().info("Baseline: " + candidate + ", the highest release in " + range + ".");
            return candidate;
        }
        if (lowerThanTargetOnly) {
            throw new MojoExecutionException("No release in " + range + " is lower than the target version " + target
                + "; set pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel");
        }
        return null;
    }

    private static boolean isRange(String version) {
        return version.startsWith("[") || version.startsWith("(");
    }

    private String target() {
        return !isBlank(targetVersion) ? targetVersion.strip() : project.getVersion();
    }

    private List<RemoteRepository> repositories() {
        List<RemoteRepository> repositories = new ArrayList<>(project.getRemoteProjectRepositories());
        repositories.addAll(project.getRemotePluginRepositories());
        return repositories;
    }

    private Level allowed(String version) throws MojoExecutionException {
        try {
            if (!isBlank(allowedLevel)) {
                if (!isBlank(targetVersion)) {
                    throw new MojoExecutionException("Set pinkypromise.allowedLevel or pinkypromise.targetVersion, "
                        + "not both");
                }
                return Level.parse(allowedLevel);
            }
            if (version == null) {
                throw new MojoExecutionException("With a local pinkypromise.baseline, set pinkypromise.allowedLevel: "
                    + "the baseline version is unknown");
            }
            return Versions.allowedLevel(version, target());
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage()
                + "; set pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel", e);
        }
    }

    private Contract baselineContract(String version) throws MojoExecutionException {
        File file = baseline;
        if (file == null) {
            String coordinates = project.getGroupId() + ":" + project.getArtifactId() + ":" + version;
            try {
                ArtifactRequest request = new ArtifactRequest(new DefaultArtifact(project.getGroupId(),
                    project.getArtifactId(), "jar", version), repositories(), null);
                file = repositorySystem.resolveArtifact(session.getRepositorySession(), request).getArtifact()
                    .getFile();
            } catch (ArtifactResolutionException e) {
                throw new MojoExecutionException("Cannot resolve the baseline " + coordinates + ". Offline, set "
                    + "pinkypromise.baseline to a local JAR, plugin.xml or contract file. " + e.getMessage(), e);
            }
            getLog().debug("Baseline " + coordinates + ": " + file);
        }
        try {
            getLog().info("Baseline contract: " + DescriptorReader.source(file.toPath()) + ".");
            return DescriptorReader.readAny(file.toPath());
        } catch (IOException | IllegalArgumentException e) {
            throw new MojoExecutionException("Cannot read the baseline " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * Returns the declared behavior changes that the baseline does not have yet. The descriptor cannot show them.
     */
    private List<Change> declaredChanges(Contract old, Contract current, String version) {
        Set<String> names = new HashSet<>(List.of("plugin"));
        for (Contract contract : List.of(old, current)) {
            contract.entries().forEach(entry -> names.add(entry.name()));
        }
        List<Change> declared = new ArrayList<>();
        for (BehaviorChange behaviorChange : behaviorChanges) {
            if (!names.contains(behaviorChange.getSubject().strip())) {
                getLog().warn("<behaviorChange> of unknown goal or parameter '" + behaviorChange.getSubject()
                    + "'; use 'plugin', a goal or goal.parameter.");
            }
            Change change = behaviorChange.toChange(version);
            if (change == null) {
                getLog().debug("Already in the baseline: " + behaviorChange);
            } else {
                if (version == null) {
                    getLog().warn("Baseline version unknown; counting " + behaviorChange);
                }
                declared.add(change);
            }
        }
        return declared;
    }

    private void warnUnusedIgnores(List<Change> changes) {
        for (Ignore ignore : ignores) {
            boolean used = changes.stream()
                .anyMatch(change -> ignore.matches(change.kind().keyword(), change.name(), change.key()));
            if (!used) {
                getLog().warn("Unused <ignore> " + ignore.getSubject()
                    + (isBlank(ignore.getKey()) ? "" : " key " + ignore.getKey())
                    + ": no matching change; remove it.");
            }
        }
    }

    private void log(Report report) {
        getLog().info("Plugin contract compared with " + report.baseline() + ": " + report.changes().size()
            + " change(s).");
        if (report.notComparableNote() != null) {
            getLog().info(report.notComparableNote());
        }
        List<String> lines = report.consoleLines();
        for (int i = 0; i < lines.size(); i++) {
            Change change = report.changes().get(i);
            String line = lines.get(i);
            if (change.effectiveLevel().exceeds(report.allowed())) {
                getLog().error(line);
            } else {
                getLog().info(line);
            }
        }
        if (report.violated()) {
            getLog().error(report.verdict());
        } else {
            getLog().info(report.verdict());
        }
    }

    private void write(Report report) throws MojoExecutionException {
        Path directory = outputDirectory.toPath();
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("pinkypromise-report.md"), report.markdown(), StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("pinkypromise-report.json"), report.json(), StandardCharsets.UTF_8);
            String summary = environment.apply(GITHUB_STEP_SUMMARY);
            if (githubSummary && !isBlank(summary)) {
                Files.writeString(Path.of(summary), report.markdown() + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot write the report: " + e.getMessage(), e);
        }
    }

    /**
     * Prints the GitHub annotations of a violated check: the verdict first, as GitHub shows only the first few
     * annotations of a step, then one per change that needs more than allowed.
     */
    private void annotate(Report report) {
        boolean enabled = githubAnnotations != null ? githubAnnotations
            : "true".equals(environment.apply(GITHUB_ACTIONS));
        if (!enabled || !report.violated()) {
            return;
        }
        String command = failOnViolation ? "error" : "warning";
        String file = annotationPath();
        List<String> contract = file != null ? contractLines() : List.of();
        PrintStream out = console();
        out.println(WorkflowCommand.format(command, null, 0, ANNOTATION_TITLE, report.verdict()));
        for (Change change : report.changes()) {
            if (change.effectiveLevel().exceeds(report.allowed())) {
                int line = lineOf(contract, change);
                out.println(WorkflowCommand.format(command, line > 0 ? file : null, line,
                    ANNOTATION_TITLE + " (" + change.level().label() + ")",
                    change.describe() + " (" + change.reason() + ")"));
            }
        }
    }

    private PrintStream console() {
        if (console == null) {
            // Whatever Maven logged so far comes first; the stream is never closed, it is the process's standard
            // output.
            System.out.flush();
            console = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        }
        return console;
    }

    /**
     * Returns the path of the contract file relative to the GitHub workspace, as annotations need it.
     *
     * @return the path with forward slashes, or {@code null} when there is no workspace or the file is not in it
     */
    private String annotationPath() {
        String workspace = environment.apply(GITHUB_WORKSPACE);
        if (isBlank(workspace) || !contractFile.isFile()) {
            return null;
        }
        Path root = Path.of(workspace).toAbsolutePath().normalize();
        Path path = contractFile.toPath().toAbsolutePath().normalize();
        return path.startsWith(root) ? root.relativize(path).toString().replace(File.separatorChar, '/') : null;
    }

    private List<String> contractLines() {
        try {
            return Files.readAllLines(contractFile.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            getLog().debug("Cannot read " + contractFile + " for the annotations: " + e.getMessage());
            return List.of();
        }
    }

    /**
     * Returns the line of a changed entry in the contract file.
     *
     * @return the 1-based line number, or 0 when the entry is not in the file, e.g. because it was removed
     */
    private static int lineOf(List<String> contract, Change change) {
        String prefix = change.kind().keyword() + " " + change.name();
        for (int i = 0; i < contract.size(); i++) {
            String line = contract.get(i);
            if (line.equals(prefix) || line.startsWith(prefix + " ")) {
                return i + 1;
            }
        }
        return 0;
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
