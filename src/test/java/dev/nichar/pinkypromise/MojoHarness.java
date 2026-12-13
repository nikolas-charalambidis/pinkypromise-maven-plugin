/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.MavenProject;

/**
 * Runs Mojos without Maven: sets their parameters by reflection and records their log.
 */
final class MojoHarness {

    /** A plugin descriptor with one goal and the parameters {@code run.name} and {@code run.greeting}. */
    static final String DESCRIPTOR = """
                                     <plugin>
                                       <artifactId>demo-maven-plugin</artifactId>
                                       <goalPrefix>demo</goalPrefix>
                                       <mojos>
                                         <mojo>
                                           <goal>run</goal>
                                           <parameters>
                                             <parameter>
                                               <name>name</name><type>java.lang.String</type><required>false</required><editable>true</editable>
                                             </parameter>
                                             <parameter>
                                               <name>greeting</name><type>java.lang.String</type><required>false</required><editable>true</editable>
                                             </parameter>
                                           </parameters>
                                           <configuration>
                                             <name implementation="java.lang.String" default-value="World">${demo.name}</name>
                                             <greeting implementation="java.lang.String" default-value="Hello">${demo.greeting}</greeting>
                                           </configuration>
                                         </mojo>
                                       </mojos>
                                     </plugin>
                                     """;

    /** The contract of {@link #DESCRIPTOR}. */
    static final String CONTRACT = """
                                   plugin demo-maven-plugin goalPrefix=demo
                                   goal run
                                   param run.greeting type=java.lang.String required=false property=demo.greeting default=Hello
                                   param run.name type=java.lang.String required=false property=demo.name default=World
                                   """;

    /** {@link #DESCRIPTOR} with {@code run.greeting} of the enum type {@code contract.ScoringStrategy}. */
    static final String ENUM_DESCRIPTOR = DESCRIPTOR.replace("<name>greeting</name><type>java.lang.String</type>",
        "<name>greeting</name><type>dev.nichar.pinkypromise.contract.ScoringStrategy</type>");

    /** The log lines, each prefixed with its level, e.g. {@code [warn] ...}. */
    final List<String> log = new ArrayList<>();

    /**
     * Prepares a Mojo: a {@code maven-plugin} project {@code dev.nichar.it:demo-maven-plugin:1.1.0}, the descriptor
     * written to {@code descriptor} and a recording log.
     *
     * @param mojo the Mojo
     * @param descriptor where to write {@link #DESCRIPTOR}
     * @return the Mojo
     * @throws IOException when the descriptor cannot be written
     */
    <T extends AbstractContractMojo> T prepare(T mojo, Path descriptor) throws IOException {
        Files.writeString(descriptor, DESCRIPTOR, StandardCharsets.UTF_8);
        mojo.project = project("maven-plugin");
        mojo.descriptor = descriptor.toFile();
        mojo.setLog(log());
        return mojo;
    }

    /**
     * Returns the log lines of a level.
     *
     * @param level e.g. {@code warn}
     * @return the messages
     */
    List<String> lines(String level) {
        String prefix = "[" + level + "] ";
        return log.stream().filter(line -> line.startsWith(prefix)).map(line -> line.substring(prefix.length()))
            .toList();
    }

    /**
     * Returns the test classes directory, the class path of a plugin with enum parameters.
     *
     * @return the runtime class path elements
     */
    static List<String> testClasspath() {
        try {
            return List.of(Path.of(MojoHarness.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .toString());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private Log log() {
        return (Log) Proxy.newProxyInstance(Log.class.getClassLoader(), new Class<?>[] {
            Log.class },
            (proxy, method, args) -> {
                String name = method.getName();
                if (name.startsWith("is")) {
                    return true;
                }
                if (args != null && args[0] instanceof CharSequence message) {
                    log.add("[" + name.toLowerCase(Locale.ROOT) + "] " + message);
                }
                return null;
            });
    }

    /**
     * Returns a project.
     *
     * @param packaging the packaging
     * @return {@code dev.nichar.it:demo-maven-plugin:1.1.0} without repositories
     */
    static MavenProject project(String packaging) {
        MavenProject project = new MavenProject();
        project.setGroupId("dev.nichar.it");
        project.setArtifactId("demo-maven-plugin");
        project.setVersion("1.1.0");
        project.setPackaging(packaging);
        project.setRemoteArtifactRepositories(List.of());
        project.setPluginArtifactRepositories(List.of());
        return project;
    }

    /**
     * Sets a field, also a private one of a superclass.
     *
     * @param target the object
     * @param name the field name
     * @param value the value
     */
    static void set(Object target, String name, Object value) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                // Declared further up.
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalArgumentException("No field " + name + " in " + target.getClass());
    }
}
