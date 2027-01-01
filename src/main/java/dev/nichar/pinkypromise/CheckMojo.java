/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import dev.nichar.pinkypromise.branch.BranchRule;
import dev.nichar.pinkypromise.branch.BranchRules;
import dev.nichar.pinkypromise.branch.Inputs;
import dev.nichar.pinkypromise.compare.Change;
import dev.nichar.pinkypromise.compare.ContractComparator;
import dev.nichar.pinkypromise.compare.Level;
import dev.nichar.pinkypromise.compare.Versions;
import dev.nichar.pinkypromise.contract.ClassReader;
import dev.nichar.pinkypromise.contract.Contract;
import dev.nichar.pinkypromise.contract.ContractFormat;
import dev.nichar.pinkypromise.contract.DescriptorReader;
import dev.nichar.pinkypromise.contract.Kind;
import dev.nichar.pinkypromise.contract.Sections;
import dev.nichar.pinkypromise.report.Report;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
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
 * and {@code targetVersion} (the project version when not set). With {@code baseBranch} or {@code ci}, the branch rules
 * derive the baseline range and the allowed level from the branch the change goes into. With a baseline in initial
 * development ({@code 0.y.z}) and {@code zeroMajorAllowsBreaking}, a derived level is raised: a minor step allows major
 * changes and a patch step minor ones, and a branch rule's {@code minor} allows major; an explicit {@code allowedLevel}
 * is kept. Without a baseline, or with a range that has no release yet, the goal does nothing.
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

    /** The prefix of the log lines of the branch rules. */
    private static final String BRANCH_RULES = "Branch rules: ";

    /** The qualifier of a SNAPSHOT version. */
    private static final String SNAPSHOT = "-SNAPSHOT";

    /** The title of the GitHub annotations. */
    private static final String ANNOTATION_TITLE = "Plugin contract";

    /** The build session, for the repository session. */
    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    private MavenSession session;

    /**
     * The project's classes and runtime dependencies, to read the constants of enum parameters, which a baseline's
     * embedded contract carries. Not read when {@code pinkypromise:embed} wrote the contract in this build.
     */
    @Parameter(defaultValue = "${project.runtimeClasspathElements}", readonly = true, required = true)
    private List<String> classpathElements = List.of();

    /**
     * The released version to compare with, resolved as {@code groupId:artifactId:jar:version} from the repositories.
     * A version range such as {@code [1.1,1.2)} or {@code [0,)} selects the highest release in it: pre-releases
     * ({@code -SNAPSHOT}, {@code -rc1}, {@code .CR1}, see {@code preReleasePattern}) are left out, and so are versions
     * not lower than the target version: {@code targetVersion}, or the project version unless it is a SNAPSHOT and
     * {@code allowedLevel} is set (by the branch rules or explicitly). An empty range, e.g. before the first
     * release of a line, skips the check.
     */
    @Parameter(property = "pinkypromise.baselineVersion")
    private String baselineVersion;

    /**
     * A regular expression that matches the whole of a pre-release version, which a {@code baselineVersion} range
     * leaves out, e.g. {@code .*-(SNAPSHOT|internal)}. When set, it alone decides. Not set: Maven's version ordering
     * decides, a version is a pre-release when Maven sorts it below its numeric part ({@code 1.2.3.CR1} and
     * {@code 1.2.3-rc-1} are below {@code 1.2.3}, while {@code 1.2.3.Final}, {@code 1.2.3-ga} and {@code 1.2.3.sp1}
     * are not).
     */
    @Parameter(property = "pinkypromise.preReleasePattern")
    private String preReleasePattern;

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
     * Follows SemVer's initial development: with a baseline {@code 0.y.z}, anything may change. A minor step of the
     * target version (e.g. {@code 0.1.0} to {@code 0.2.0}) then allows major changes and a patch step minor ones, and
     * a branch rule's {@code minor} allows {@code major}. An explicit {@code allowedLevel} is kept. With {@code false},
     * a 0.y.z version follows the same rules as 1.0.0 and above.
     */
    @Parameter(property = "pinkypromise.zeroMajorAllowsBreaking", defaultValue = "true")
    private boolean zeroMajorAllowsBreaking = true;

    /**
     * The branch the change goes into: a pull request's target branch, or the pushed branch. The first of the
     * {@code branchRules} that matches it derives {@code baselineVersion} and {@code allowedLevel} when they are not
     * set. Not set: read from the CI's environment with {@code ci}, otherwise nothing is derived.
     */
    @Parameter(property = "pinkypromise.baseBranch")
    private String baseBranch;

    /**
     * The source branch of a pull request, e.g. {@code dependabot/maven/foo}: a branch rule with a
     * {@code sourceBranch} matches only when it is known and matches. Not set: read from the CI's environment with
     * {@code ci}; a push has none.
     */
    @Parameter(property = "pinkypromise.sourceBranch")
    private String sourceBranch;

    /**
     * The milestone of the change, e.g. {@code 2.0.0}: the highest level of a branch rule's {@code milestones} and
     * {@code majorMilestone} that match it raises the allowed level. Not set: read from the CI's environment with
     * {@code ci}, where the CI has one.
     */
    @Parameter(property = "pinkypromise.milestone")
    private String milestone;

    /**
     * Reads {@code baseBranch}, {@code sourceBranch} and {@code milestone} from a CI's environment when they are not
     * set: {@code github},
     * {@code gitlab}, {@code bitbucket}, {@code azure}, {@code jenkins}, or {@code auto} to detect the CI. A tag build
     * has no base branch, so nothing is derived.
     */
    @Parameter(property = "pinkypromise.ci")
    private String ci;

    /**
     * The rules that map the base branch to the baseline and the allowed level; the first whose {@code branch} matches
     * wins, and one with {@code skip} skips the check. Not set: {@code release/{X}.{Y}.x} gives
     * {@code [{X}.{Y},{X}.{Y+1})} and {@code patch}, any other branch
     * {@code [0,)} and {@code minor}, or {@code major} with a milestone {@code X.0.0}.
     */
    @Parameter
    private List<BranchRule> branchRules = new ArrayList<>();

    /**
     * The extra contract sections of the build: one {@code <section>.txt} per section, written by the build (e.g. a
     * test) in the contract file format, {@code <section> <name> key=value...}. Each section is compared with the
     * same section of the baseline JAR, which carries them at {@code META-INF/pinkypromise/extra/}; the default puts
     * them there. A section that only one of the two has is not compared.
     */
    @Parameter(property = "pinkypromise.sectionsDirectory", defaultValue = "${project.build.outputDirectory}/META-INF/pinkypromise/extra")
    private File sectionsDirectory;

    /**
     * Accepted changes, each with a mandatory justification. They are reported but do not count; one with
     * {@code until} counts only while the baseline is older than that version.
     */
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

    /** Whether the branch rules set {@code allowedLevel}, so initial development may raise it. */
    private boolean levelFromBranchRules;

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
        if (applyBranchRules()) {
            return;
        }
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
        Contract current = withSections(builtContract());
        logSections(old, current);
        List<Ignore> active = activeIgnores(version);
        List<Change> changes = new ArrayList<>(ContractComparator.compare(old, current, active));
        warnUnusedIgnores(active, changes);
        changes.addAll(declaredChanges(old, current, version));

        String label = version != null ? version : baseline.getName();
        String next = version != null
            ? Versions.nextVersion(version, ContractComparator.level(changes), zeroMajorAllowsBreaking)
            : null;
        Report report = new Report(label, changes, allowed, ContractComparator.notComparable(old, current), next);
        ReportOutput.log(getLog(), report);
        ReportOutput.write(report, outputDirectory.toPath(), githubSummary ? environment.apply(GITHUB_STEP_SUMMARY)
            : null);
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
     * Sets {@code baselineVersion} and {@code allowedLevel} from the branch rules, unless they are set explicitly.
     * Without {@code baseBranch} and {@code ci}, nothing is derived. A matching rule with {@code skip} skips the check,
     * unless a baseline is set explicitly.
     *
     * @return {@code true} when a branch rule skips the check
     */
    private boolean applyBranchRules() throws MojoExecutionException {
        BranchRules.Derivation derivation;
        try {
            BranchRules rules = new BranchRules(branchRules);
            if (isBlank(baseBranch) && isBlank(ci)) {
                return false;
            }
            derivation = rules.derive(Inputs.resolve(baseBranch, sourceBranch, milestone, ci, environment,
                getLog()::warn));
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        String explicitBaseline = baseline != null ? "pinkypromise.baseline"
            : isBlank(baselineVersion) ? null : "pinkypromise.baselineVersion";
        if (derivation.skip()) {
            if (explicitBaseline == null) {
                getLog().info(derivation.summary());
                return true;
            }
            getLog().info(BRANCH_RULES + derivation.reason() + ", but " + explicitBaseline + " is set, so the check "
                + "runs.");
            return false;
        }
        getLog().info(derivation.summary());
        if (!derivation.derived()) {
            return false;
        }
        if (explicitBaseline == null) {
            baselineVersion = derivation.baselineVersion();
        } else {
            getLog().info(BRANCH_RULES + explicitBaseline + " is set, it wins over the derived baseline.");
        }
        String explicitLevel = !isBlank(allowedLevel) ? "pinkypromise.allowedLevel"
            : isBlank(targetVersion) ? null : "pinkypromise.targetVersion";
        if (explicitLevel == null) {
            allowedLevel = derivation.allowedLevel().label();
            levelFromBranchRules = true;
        } else {
            getLog().info(BRANCH_RULES + explicitLevel + " is set, it wins over the derived allowed level.");
        }
        return false;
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
        Pattern preRelease = preReleasePattern();
        String coordinates = project.getGroupId() + ":" + project.getArtifactId() + ":" + range;
        List<Version> versions;
        try {
            VersionRangeRequest request = new VersionRangeRequest(new DefaultArtifact(project.getGroupId(),
                project.getArtifactId(), "jar", range), repositories(), null);
            versions = repositorySystem.resolveVersionRange(session.getRepositorySession(), request).getVersions();
        } catch (VersionRangeResolutionException e) {
            throw new MojoExecutionException("Cannot resolve the versions " + coordinates + ": " + e.getMessage(), e);
        }
        String target = ceiling();
        boolean lowerThanTargetOnly = false;
        for (int i = versions.size() - 1; i >= 0; i--) {
            String candidate = versions.get(i).toString();
            if (Versions.isPreRelease(candidate, preRelease)) {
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
                + "; " + lowerThanTargetAdvice(target));
        }
        return null;
    }

    /**
     * Returns the version that a baseline from a range must be lower than: the target version when it is a release,
     * so a build of a version that is already released (e.g. a re-run of the release) does not compare with itself.
     * When the allowed level comes from the step to the target version, that step needs a lower baseline, so the target
     * version counts even when it is a SNAPSHOT.
     *
     * @return the version, or {@code null} for none: a SNAPSHOT project version, e.g. the CI-friendly
     * {@code 0.0.0-SNAPSHOT}, with {@code allowedLevel} set and no {@code targetVersion}
     */
    private String ceiling() {
        String target = target();
        return isBlank(allowedLevel) || !isBlank(targetVersion) || !target.endsWith(SNAPSHOT) ? target : null;
    }

    private String lowerThanTargetAdvice(String target) {
        if (target.endsWith(SNAPSHOT) && isBlank(targetVersion)) {
            return "set pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel";
        }
        return "is " + target + " released already? Raise " + (isBlank(targetVersion) ? "the project version"
            : "pinkypromise.targetVersion") + ", or set pinkypromise.baselineVersion to a lower release";
    }

    private Pattern preReleasePattern() throws MojoExecutionException {
        if (isBlank(preReleasePattern)) {
            return null;
        }
        try {
            return Pattern.compile(preReleasePattern.strip());
        } catch (PatternSyntaxException e) {
            throw new MojoExecutionException("pinkypromise.preReleasePattern is not a valid regular expression: "
                + e.getMessage(), e);
        }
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
                Level level = Level.parse(allowedLevel);
                return levelFromBranchRules && level == Level.MINOR ? initialDevelopment(version, level) : level;
            }
            if (version == null) {
                throw new MojoExecutionException("With a local pinkypromise.baseline, set pinkypromise.allowedLevel: "
                    + "the baseline version is unknown");
            }
            Level step = Versions.allowedLevel(version, target());
            return step == Level.MAJOR ? step : initialDevelopment(version, step);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage()
                + "; set pinkypromise.targetVersion (e.g. 1.2.0) or pinkypromise.allowedLevel", e);
        }
    }

    /**
     * Raises a derived allowed level by one when the baseline is in initial development ({@code 0.y.z}) and
     * {@code zeroMajorAllowsBreaking} is on.
     *
     * @param version the baseline version, or {@code null} when unknown
     * @param level the derived level, lower than major
     * @return the raised level, or the level itself
     */
    private Level initialDevelopment(String version, Level level) {
        if (!zeroMajorAllowsBreaking || version == null || !Versions.initialDevelopment(version)) {
            return level;
        }
        Level raised = level == Level.PATCH ? Level.MINOR : Level.MAJOR;
        getLog().info("Baseline " + version + " is in initial development (0.y.z): " + raised.label() + " changes are "
            + "allowed (pinkypromise.zeroMajorAllowsBreaking).");
        return raised;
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
        return ContractFiles.read(getLog(), "Baseline", file);
    }

    /**
     * Returns the current contract with the part that needs the plugin's classes. When {@code pinkypromise:embed} wrote
     * it in this build, at least as late as the plugin descriptor, it is reused, so the classes are not read twice and
     * a type that cannot be loaded is warned about once; otherwise the classes are read.
     */
    private Contract builtContract() throws MojoExecutionException {
        Path embedded = freshEmbeddedContract();
        if (embedded != null) {
            try {
                Contract contract = ContractFormat.parse(Files.readString(embedded, StandardCharsets.UTF_8));
                if (ClassReader.SCHEMA.equals(contract.schema())) {
                    getLog().info("Current contract: " + DescriptorReader.EMBEDDED_PATH + ", embedded in this build.");
                    return contract;
                }
                getLog().debug("The embedded contract " + embedded + " has other keys than this version writes; "
                    + "reading the classes.");
            } catch (IOException | IllegalArgumentException e) {
                getLog().debug("Cannot read the embedded contract " + embedded + ", reading the classes: "
                    + e.getMessage());
            }
        }
        return currentContract(classpathElements);
    }

    /**
     * Returns the contract that {@code pinkypromise:embed} wrote to the build output, when it is at least as new as the
     * plugin descriptor, so it was written from it.
     *
     * @return the file, or {@code null} when it is missing or older than the descriptor
     */
    private Path freshEmbeddedContract() {
        String output = project.getBuild().getOutputDirectory();
        if (output == null || !descriptor.isFile()) {
            return null;
        }
        Path file = Path.of(output).resolve(DescriptorReader.EMBEDDED_PATH);
        if (!Files.isRegularFile(file)) {
            getLog().debug("No embedded contract at " + file + "; reading the classes.");
            return null;
        }
        try {
            if (Files.getLastModifiedTime(file).compareTo(Files.getLastModifiedTime(descriptor.toPath())) < 0) {
                getLog().debug("The embedded contract " + file + " is older than " + descriptor
                    + "; reading the classes.");
                return null;
            }
        } catch (IOException e) {
            getLog().debug("Cannot read the time of " + file + "; reading the classes: " + e.getMessage());
            return null;
        }
        getLog().debug("Reusing the embedded contract " + file + " of this build.");
        return file;
    }

    /** Returns the current contract with the extra sections the build wrote to {@code sectionsDirectory}. */
    private Contract withSections(Contract contract) throws MojoExecutionException {
        if (sectionsDirectory == null) {
            return contract;
        }
        try {
            return Sections.with(contract, Sections.read(sectionsDirectory.toPath()));
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot read the extra sections in " + sectionsDirectory + ": "
                + e.getMessage(), e);
        }
    }

    /**
     * Logs the extra sections that are compared, and warns about the sections of the baseline that the build did not
     * write, e.g. because the test that writes them was skipped.
     */
    private void logSections(Contract old, Contract current) {
        List<String> compared = new ArrayList<>();
        for (Kind kind : old.schema().keys().keySet()) {
            if (!kind.section()) {
                continue;
            }
            if (current.schema().has(kind)) {
                compared.add(kind.keyword());
            } else {
                getLog().warn("Extra section " + kind.keyword() + " of the baseline is not in " + sectionsDirectory
                    + ", so it is not compared. Did the build skip the step that writes it (e.g. -DskipTests)?");
            }
        }
        if (!compared.isEmpty()) {
            getLog().info("Extra sections compared: " + String.join(", ", compared) + ".");
        }
    }

    /**
     * Returns the declared behavior changes that the baseline does not have yet. The descriptor cannot show them.
     */
    private List<Change> declaredChanges(Contract old, Contract current, String version) {
        Set<String> names = new HashSet<>(List.of("plugin"));
        for (Contract contract : List.of(old, current)) {
            contract.entries().stream().filter(entry -> !entry.kind().section())
                .forEach(entry -> names.add(entry.name()));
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

    /**
     * Returns the ignores that count against the baseline, and warns for each expired one. With an unknown baseline
     * version (a local baseline file), all count.
     */
    private List<Ignore> activeIgnores(String version) {
        List<Ignore> active = new ArrayList<>();
        for (Ignore ignore : ignores) {
            if (ignore.expired(version)) {
                getLog().warn("Expired <ignore> " + describe(ignore) + ": baseline " + version
                    + " is not older than until " + ignore.getUntil().strip() + "; remove it.");
            } else {
                active.add(ignore);
            }
        }
        return active;
    }

    private static String describe(Ignore ignore) {
        return ignore.getSubject() + (isBlank(ignore.getKey()) ? "" : " key " + ignore.getKey());
    }

    private void warnUnusedIgnores(List<Ignore> active, List<Change> changes) {
        for (Ignore ignore : active) {
            boolean used = changes.stream()
                .anyMatch(change -> ignore.matches(change.kind(), change.name(), change.key()));
            if (!used) {
                getLog().warn("Unused <ignore> " + describe(ignore) + ": no matching change; remove it.");
            }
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
            if (report.exceeds(change)) {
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
