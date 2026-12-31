/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DescriptorReaderTest {

    private static Contract read(String xml) throws IOException {
        return DescriptorReader.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void matchesTheReferenceDumpOfFacepalm() throws IOException {
        Contract contract;
        try (InputStream in = getClass().getResourceAsStream("/facepalm/plugin.xml")) {
            contract = DescriptorReader.read(in);
        }
        String reference;
        try (InputStream in = getClass().getResourceAsStream("/facepalm/plugin-contract.txt")) {
            reference = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        String withoutComments = reference.lines().filter(line -> !line.startsWith("#"))
            .map(line -> line + "\n").reduce("", String::concat);
        assertThat(ContractFormat.format(contract)).isEqualTo(withoutComments);
    }

    @Test
    void readsTheMojoClassOfEachGoal() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/facepalm/plugin.xml")) {
            assertThat(DescriptorReader.implementations(in)).containsExactly(
                Map.entry("report", "dev.nichar.facepalm.FacepalmReportMojo"),
                Map.entry("scan", "dev.nichar.facepalm.FacepalmMojo"));
        }
        String withoutImplementation = "<plugin><mojos><mojo><goal>run</goal></mojo></mojos></plugin>";
        assertThat(DescriptorReader.implementations(new ByteArrayInputStream(withoutImplementation
            .getBytes(StandardCharsets.UTF_8)))).isEmpty();
    }

    @Test
    void readsTheConfiguratorOfEachGoalThatDeclaresOne() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/facepalm/plugin.xml")) {
            assertThat(DescriptorReader.configurators(in)).containsExactly(
                Map.entry("scan", "comma-separated-configurator"));
        }
        String emptyConfigurator = "<plugin><mojos><mojo><goal>run</goal><configurator> </configurator></mojo>"
            + "</mojos></plugin>";
        assertThat(DescriptorReader.configurators(new ByteArrayInputStream(emptyConfigurator
            .getBytes(StandardCharsets.UTF_8)))).isEmpty();
    }

    @Test
    void readsGoalsAndEditableParameters() throws IOException {
        Contract contract = read(
            """
            <plugin>
              <artifactId>demo-maven-plugin</artifactId>
              <goalPrefix>demo</goalPrefix>
              <requiredJavaVersion>17</requiredJavaVersion>
              <mojos>
                <mojo>
                  <goal>run</goal>
                  <phase>verify</phase>
                  <requiresProject>true</requiresProject>
                  <aggregator>false</aggregator>
                  <threadSafe>true</threadSafe>
                  <description>Runs.</description>
                  <parameters>
                    <parameter>
                      <name>skip</name><type>boolean</type><required>false</required><editable>true</editable>
                      <description>Skips.</description>
                    </parameter>
                    <parameter>
                      <name>project</name><type>org.apache.maven.project.MavenProject</type>
                      <required>true</required><editable>false</editable>
                    </parameter>
                    <parameter>
                      <name>out</name><alias>output</alias><type>java.io.File</type><required>true</required>
                      <editable>true</editable><deprecated>Use target.</deprecated>
                    </parameter>
                  </parameters>
                  <configuration>
                    <skip implementation="boolean" default-value="false">${demo.skip}</skip>
                    <out implementation="java.io.File" default-value="${project.build.directory}/out"/>
                    <project implementation="org.apache.maven.project.MavenProject">${project}</project>
                  </configuration>
                </mojo>
                <mojo>
                  <goal>help</goal>
                  <requiresProject>false</requiresProject>
                </mojo>
              </mojos>
            </plugin>
            """);

        assertThat(ContractFormat.format(contract)).isEqualTo(
            """
            plugin demo-maven-plugin goalPrefix=demo requiredJavaVersion=17
            goal help requiresProject=false
            goal run phase=verify requiresProject=true aggregator=false threadSafe=true
            param run.out alias=output type=java.io.File required=true default=${project.build.directory}/out \
            deprecated=true
            param run.skip type=boolean required=false property=demo.skip default=false
            """);
    }

    @Test
    void readsGoalAttributesThatDifferFromMavensDefaults() throws IOException {
        Contract contract = read(
            """
            <plugin>
              <artifactId>demo</artifactId>
              <mojos>
                <mojo>
                  <goal>fork</goal>
                  <requiresDependencyResolution>test</requiresDependencyResolution>
                  <requiresDependencyCollection>runtime</requiresDependencyCollection>
                  <requiresOnline>true</requiresOnline>
                  <executePhase>generate-sources</executePhase>
                  <executeGoal>prepare</executeGoal>
                  <executeLifecycle>demo</executeLifecycle>
                  <inheritedByDefault>false</inheritedByDefault>
                  <requiresDirectInvocation>true</requiresDirectInvocation>
                  <instantiationStrategy>singleton</instantiationStrategy>
                  <threadSafe>true</threadSafe>
                  <deprecated>Use run.</deprecated>
                </mojo>
                <mojo>
                  <goal>run</goal>
                  <phase>verify</phase>
                  <requiresDependencyResolution></requiresDependencyResolution>
                  <requiresOnline>false</requiresOnline>
                  <inheritedByDefault>true</inheritedByDefault>
                  <requiresDirectInvocation>false</requiresDirectInvocation>
                  <instantiationStrategy>per-lookup</instantiationStrategy>
                  <executionStrategy>once-per-session</executionStrategy>
                </mojo>
              </mojos>
            </plugin>
            """);

        assertThat(ContractFormat.format(contract)).isEqualTo(
            """
            plugin demo
            goal fork threadSafe=true requiresDependencyResolution=test requiresDependencyCollection=runtime \
            requiresOnline=true executePhase=generate-sources executeGoal=prepare executeLifecycle=demo \
            inheritedByDefault=false requiresDirectInvocation=true instantiationStrategy=singleton deprecated=true
            goal run phase=verify
            """);
        for (Entry entry : contract.entries()) {
            assertThat(Schema.DESCRIPTOR.keys().get(entry.kind())).as("declared keys of %s", entry.kind())
                .containsAll(entry.attributes().keySet());
        }
    }

    @Test
    void readsANamespacedDescriptor() throws IOException {
        Contract contract = read(
            """
            <plugin xmlns="http://maven.apache.org/PLUGIN/2.0.0">
              <artifactId>demo</artifactId>
              <mojos><mojo><goal>run</goal>
                <parameters><parameter><name>level</name><type>int</type><editable>true</editable></parameter>
                </parameters>
                <configuration><level>${project.version} build</level></configuration>
              </mojo></mojos>
            </plugin>
            """);

        assertThat(ContractFormat.format(contract)).isEqualTo(
            """
            plugin demo
            goal run
            param run.level type=int expression="${project.version} build"
            """);
    }

    @Test
    void rejectsOtherDocuments() {
        assertThatThrownBy(() -> read("<project/>")).isInstanceOf(IOException.class).hasMessageContaining("project");
        assertThatThrownBy(() -> read("<plugin>")).isInstanceOf(IOException.class);
    }

    @Test
    void doesNotResolveExternalEntities(@TempDir Path dir) throws IOException {
        Path secret = Files.writeString(dir.resolve("secret.txt"), "TOP-SECRET");
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE plugin [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]>"
            + "<plugin><artifactId>&x;</artifactId></plugin>";

        try {
            assertThat(ContractFormat.format(read(xml))).doesNotContain("TOP-SECRET");
        } catch (IOException e) {
            assertThat(e).hasMessageNotContaining("TOP-SECRET");
        }
    }

    @Test
    void readsJarsXmlAndContractFiles(@TempDir Path dir) throws IOException {
        String xml = "<plugin><artifactId>demo</artifactId><goalPrefix>d</goalPrefix></plugin>";
        Path jar = dir.resolve("demo.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(DescriptorReader.DESCRIPTOR_PATH));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        Path descriptor = Files.writeString(dir.resolve("plugin.xml"), xml);
        Path dump = Files.writeString(dir.resolve("contract.txt"), "# comment\nplugin demo goalPrefix=d\n");

        String expected = "plugin demo goalPrefix=d\n";
        assertThat(ContractFormat.format(DescriptorReader.readAny(jar))).isEqualTo(expected);
        assertThat(ContractFormat.format(DescriptorReader.readAny(descriptor))).isEqualTo(expected);
        assertThat(ContractFormat.format(DescriptorReader.readAny(dump))).isEqualTo(expected);
    }

    @Test
    void prefersTheEmbeddedContractOfAJar(@TempDir Path dir) throws IOException {
        String xml = "<plugin><artifactId>demo</artifactId><goalPrefix>d</goalPrefix></plugin>";
        String embedded = "# Plugin contract of demo\n# keys plugin: goalPrefix\nplugin demo goalPrefix=embedded\n";
        Path jar = dir.resolve("demo-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(DescriptorReader.DESCRIPTOR_PATH));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(DescriptorReader.EMBEDDED_PATH));
            zip.write(embedded.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        Contract contract = DescriptorReader.readAny(jar);

        assertThat(ContractFormat.format(contract)).isEqualTo("plugin demo goalPrefix=embedded\n");
        assertThat(contract.schema().keys()).containsOnlyKeys(Kind.PLUGIN);
        assertThat(DescriptorReader.source(jar))
            .isEqualTo("META-INF/pinkypromise/plugin-contract.txt in demo-1.0.0.jar");
    }

    @Test
    void namesTheSourceOfAContract(@TempDir Path dir) throws IOException {
        String xml = "<plugin><artifactId>demo</artifactId></plugin>";
        Path jar = dir.resolve("demo.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(DescriptorReader.DESCRIPTOR_PATH));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        assertThat(DescriptorReader.source(jar)).isEqualTo("META-INF/maven/plugin.xml in demo.jar");
        assertThat(DescriptorReader.readAny(jar).schema()).isEqualTo(Schema.DESCRIPTOR);
        assertThat(DescriptorReader.source(dir.resolve("contract.txt"))).isEqualTo("contract.txt");
    }

    @Test
    void failsOnAJarWithoutDescriptor(@TempDir Path dir) throws IOException {
        Path jar = dir.resolve("empty.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("x.txt"));
            zip.closeEntry();
        }

        assertThatThrownBy(() -> DescriptorReader.readJar(jar)).hasMessageContaining("Maven plugin");
    }

    @Test
    void readsTheExtraSectionsOfAJar(@TempDir Path dir) throws IOException {
        String xml = "<plugin><artifactId>demo</artifactId><goalPrefix>d</goalPrefix></plugin>";
        Path jar = dir.resolve("demo-1.0.0.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(DescriptorReader.DESCRIPTOR_PATH));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(Sections.JAR_DIRECTORY + "pattern.txt"));
            zip.write("pattern JWT risk=80\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        Contract contract = DescriptorReader.readAny(jar);

        assertThat(ContractFormat.format(contract)).isEqualTo("plugin demo goalPrefix=d\npattern JWT risk=80\n");
        assertThat(contract.schema()).isEqualTo(Schema.DESCRIPTOR.with(Kind.section("pattern")));
    }
}
