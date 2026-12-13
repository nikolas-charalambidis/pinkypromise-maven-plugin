/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Extra contract sections: contract parts outside the plugin descriptor that the plugin's build writes, one file
 * {@code <section>.txt} per section, such as the pattern names of a scanner. Every line of a section is
 * {@code <section> <name> key=value...} ({@link ContractFormat#parseSection(Kind, String)}); the name identifies the
 * line.
 *
 * <p>
 * The build writes the files to {@code META-INF/pinkypromise/extra/} in its output directory, so the JAR carries them
 * at {@link #JAR_DIRECTORY}, where {@code pinkypromise:check} reads them from a baseline JAR. Only {@code .txt} files
 * directly in the directory are sections; other files and subdirectories are left out.
 * </p>
 */
public final class Sections {

    /** Location of the extra sections inside a plugin JAR, one {@code <section>.txt} per section. */
    public static final String JAR_DIRECTORY = "META-INF/pinkypromise/extra/";

    /** The file extension of a section file. */
    private static final String EXTENSION = ".txt";

    private Sections() {
    }

    /**
     * Reads the sections of a directory.
     *
     * @param directory the directory, e.g. {@code target/classes/META-INF/pinkypromise/extra}
     * @return the entries by section, sorted by section name; empty when the directory does not exist
     * @throws IOException when a file cannot be read, or its name or a line is invalid
     */
    public static Map<Kind, List<Entry>> read(Path directory) throws IOException {
        Map<Kind, List<Entry>> sections = new TreeMap<>();
        if (!Files.isDirectory(directory)) {
            return sections;
        }
        List<Path> files;
        try (Stream<Path> list = Files.list(directory)) {
            files = list.filter(Files::isRegularFile).toList();
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            if (name.endsWith(EXTENSION)) {
                add(sections, name, Files.readString(file, StandardCharsets.UTF_8));
            }
        }
        return sections;
    }

    /**
     * Reads the sections of a plugin JAR, the entries {@code META-INF/pinkypromise/extra/<section>.txt}.
     *
     * @param zip the JAR
     * @return the entries by section, sorted by section name; empty when the JAR has none
     * @throws IOException when an entry cannot be read, or its name or a line is invalid
     */
    public static Map<Kind, List<Entry>> read(ZipFile zip) throws IOException {
        Map<Kind, List<Entry>> sections = new TreeMap<>();
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String path = entry.getName();
            String name = path.substring(Math.min(path.length(), JAR_DIRECTORY.length()));
            if (path.startsWith(JAR_DIRECTORY) && !entry.isDirectory() && name.indexOf('/') < 0
                && name.endsWith(EXTENSION)) {
                try (InputStream in = zip.getInputStream(entry)) {
                    add(sections, name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return sections;
    }

    /**
     * Returns a contract with the lines of the sections after its own, and the sections as kinds of its schema, so
     * a section that only one of two contracts has is not compared.
     *
     * @param contract the contract
     * @param sections the entries by section
     * @return the contract with the sections
     */
    public static Contract with(Contract contract, Map<Kind, List<Entry>> sections) {
        List<Entry> entries = new ArrayList<>(contract.entries());
        Schema schema = contract.schema();
        for (Map.Entry<Kind, List<Entry>> section : sections.entrySet()) {
            entries.addAll(section.getValue());
            schema = schema.with(section.getKey());
        }
        return new Contract(entries, schema);
    }

    private static void add(Map<Kind, List<Entry>> sections, String fileName, String text) throws IOException {
        try {
            Kind kind = Kind.section(fileName.substring(0, fileName.length() - EXTENSION.length()));
            sections.put(kind, ContractFormat.parseSection(kind, text));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid section " + fileName + ": " + e.getMessage(), e);
        }
    }
}
