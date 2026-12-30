package dev.nichar.it;

import java.io.File;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Reports, with the same custom configurator but no parameter of a bean type: nothing to warn about.
 */
@Mojo(name = "report", threadSafe = true, configurator = "comma-separated")
public class ReportMojo extends AbstractMojo {

    /** Where the report is written. */
    @Parameter(defaultValue = "${project.build.directory}/report.txt")
    private File output;

    @Override
    public void execute() {
        getLog().info("Report: " + output);
    }
}
