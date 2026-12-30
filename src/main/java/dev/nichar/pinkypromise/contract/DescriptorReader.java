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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads the contract of a plugin descriptor ({@code META-INF/maven/plugin.xml}). Descriptions and read-only
 * parameters are left out; goals and parameters are sorted by name, so the order of the descriptor does not matter.
 */
public final class DescriptorReader {

    /** Location of the plugin descriptor inside a plugin JAR. */
    public static final String DESCRIPTOR_PATH = "META-INF/maven/plugin.xml";

    /** Location of the contract that {@code pinkypromise:embed} writes into a plugin JAR. */
    public static final String EMBEDDED_PATH = "META-INF/pinkypromise/plugin-contract.txt";

    /** A configuration value that is only a {@code ${property}} reference, i.e. a {@code -D} property. */
    private static final Pattern PROPERTY = Pattern.compile("^\\$\\{([^}]+)}$");

    /**
     * Maven's default values of goal attributes. A goal attribute equal to its default is left out of the contract,
     * and a missing one means the default, so goals that keep the defaults keep their contract lines.
     */
    public static final Map<String, String> GOAL_DEFAULTS = Map.of("requiresOnline", "false", "inheritedByDefault",
        "true", "requiresDirectInvocation", "false", "instantiationStrategy", "per-lookup");

    /**
     * Goal attributes written only when they differ from Maven's default ({@link #GOAL_DEFAULTS}, or not set), in
     * contract order.
     */
    private static final List<String> GOAL_KEYS = List.of("requiresDependencyResolution",
        "requiresDependencyCollection", "requiresOnline", "executePhase", "executeGoal", "executeLifecycle",
        "inheritedByDefault", "requiresDirectInvocation", "instantiationStrategy");

    private DescriptorReader() {
    }

    /**
     * Reads the contract of a plugin descriptor, of a plugin JAR or of a contract file, by the file name.
     *
     * @param file a {@code .xml} descriptor, a {@code .jar}, or a contract file
     * @return the contract
     * @throws IOException when the file cannot be read or parsed
     */
    public static Contract readAny(Path file) throws IOException {
        String name = file.getFileName().toString();
        if (name.endsWith(".jar")) {
            return readJar(file);
        }
        if (name.endsWith(".xml")) {
            try (InputStream in = Files.newInputStream(file)) {
                return read(in);
            }
        }
        return ContractFormat.parse(Files.readString(file));
    }

    /**
     * Tells where {@link #readAny(Path)} reads the contract of a file from.
     *
     * @param file a {@code .xml} descriptor, a {@code .jar}, or a contract file
     * @return the file name, for a JAR prefixed with the entry, e.g.
     * {@code META-INF/pinkypromise/plugin-contract.txt in demo-1.0.0.jar}
     * @throws IOException when the JAR cannot be read
     */
    public static String source(Path file) throws IOException {
        String name = file.getFileName().toString();
        if (!name.endsWith(".jar")) {
            return name;
        }
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return (zip.getEntry(EMBEDDED_PATH) != null ? EMBEDDED_PATH : DESCRIPTOR_PATH) + " in " + name;
        }
    }

    /**
     * Reads the contract of a plugin JAR: the embedded contract written by {@code pinkypromise:embed} when the JAR has
     * one, otherwise the plugin descriptor, followed by the extra sections of the JAR ({@link Sections}).
     *
     * @param jar the plugin JAR
     * @return the contract
     * @throws IOException when the JAR has neither or it cannot be parsed
     */
    public static Contract readJar(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return Sections.with(readJarContract(zip, jar), Sections.read(zip));
        }
    }

    private static Contract readJarContract(ZipFile zip, Path jar) throws IOException {
        ZipEntry embedded = zip.getEntry(EMBEDDED_PATH);
        if (embedded != null) {
            try (InputStream in = zip.getInputStream(embedded)) {
                return ContractFormat.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        ZipEntry entry = zip.getEntry(DESCRIPTOR_PATH);
        if (entry == null) {
            throw new IOException("No " + DESCRIPTOR_PATH + " in " + jar + "; is it a Maven plugin?");
        }
        try (InputStream in = zip.getInputStream(entry)) {
            return read(in);
        }
    }

    /**
     * Reads the contract of a plugin descriptor.
     *
     * @param in the descriptor XML
     * @return the contract
     * @throws IOException when the XML cannot be parsed
     */
    public static Contract read(InputStream in) throws IOException {
        Element root = root(in);

        List<Entry> entries = new ArrayList<>();
        Map<String, String> plugin = new LinkedHashMap<>();
        plugin.put("goalPrefix", text(root, "goalPrefix"));
        plugin.put("requiredJavaVersion", text(root, "requiredJavaVersion"));
        plugin.put("requiredMavenVersion", text(root, "requiredMavenVersion"));
        entries.add(entry(Kind.PLUGIN, text(root, "artifactId"), plugin));

        List<Element> mojos = children(child(root, "mojos"), "mojo");
        mojos.sort(Comparator.comparing(m -> String.valueOf(text(m, "goal"))));
        for (Element mojo : mojos) {
            readGoal(mojo, entries);
        }
        return new Contract(entries);
    }

    /**
     * Reads the Mojo class of each goal of a plugin descriptor, where {@link ClassReader} looks up the generic types
     * of collection parameters, which {@code plugin.xml} gives without their element type.
     *
     * @param in the descriptor XML
     * @return the fully qualified class names by goal, in descriptor order
     * @throws IOException when the XML cannot be parsed
     */
    public static Map<String, String> implementations(InputStream in) throws IOException {
        return byGoal(in, "implementation");
    }

    /**
     * Reads the configurator of each goal of a plugin descriptor that declares one: the role hint of the
     * {@code ComponentConfigurator} Maven configures the Mojo with ({@code @Mojo(configurator = ...)}). It is not part
     * of the contract: users do not see it, but a custom configurator may read the configuration into other types than
     * the parameter types, so the properties {@link ClassReader} reads from them may not match the POM.
     *
     * @param in the descriptor XML
     * @return the configurator role hints by goal, in descriptor order; goals without one are left out
     * @throws IOException when the XML cannot be parsed
     */
    public static Map<String, String> configurators(InputStream in) throws IOException {
        return byGoal(in, "configurator");
    }

    /** Returns the non-empty text of a child element of each {@code <mojo>} by goal, in descriptor order. */
    private static Map<String, String> byGoal(InputStream in, String name) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        for (Element mojo : children(child(root(in), "mojos"), "mojo")) {
            String goal = text(mojo, "goal");
            String value = text(mojo, name);
            if (goal != null && value != null && !value.isEmpty()) {
                values.put(goal, value);
            }
        }
        return values;
    }

    /** Parses a plugin descriptor and returns its root element. */
    private static Element root(InputStream in) throws IOException {
        Element root;
        try {
            root = builder().parse(in).getDocumentElement();
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException("Cannot parse the plugin descriptor: " + e.getMessage(), e);
        }
        if (!"plugin".equals(localName(root))) {
            throw new IOException("Not a plugin descriptor: the root element is <" + localName(root) + ">");
        }
        return root;
    }

    private static void readGoal(Element mojo, List<Entry> entries) {
        String goal = text(mojo, "goal");
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("phase", text(mojo, "phase"));
        attributes.put("requiresProject", text(mojo, "requiresProject"));
        attributes.put("aggregator", text(mojo, "aggregator"));
        attributes.put("threadSafe", text(mojo, "threadSafe"));
        for (String key : GOAL_KEYS) {
            String value = text(mojo, key);
            boolean isDefault = value == null || value.isEmpty() || value.equals(GOAL_DEFAULTS.get(key));
            attributes.put(key, isDefault ? null : value);
        }
        attributes.put("deprecated", child(mojo, "deprecated") != null ? "true" : null);
        entries.add(entry(Kind.GOAL, goal, attributes));

        Map<String, Element> configuration = new HashMap<>();
        for (Element element : children(child(mojo, "configuration"), null)) {
            configuration.put(localName(element), element);
        }
        List<Element> parameters = new ArrayList<>();
        for (Element parameter : children(child(mojo, "parameters"), "parameter")) {
            if ("true".equals(text(parameter, "editable"))) {
                parameters.add(parameter);
            }
        }
        parameters.sort(Comparator.comparing(p -> String.valueOf(text(p, "name"))));
        for (Element parameter : parameters) {
            String name = text(parameter, "name");
            Element config = configuration.get(name);
            String value = config != null ? config.getTextContent().strip() : "";
            Matcher property = PROPERTY.matcher(value);
            boolean isProperty = property.matches();
            Map<String, String> param = new LinkedHashMap<>();
            param.put("alias", text(parameter, "alias"));
            param.put("type", text(parameter, "type"));
            param.put("required", text(parameter, "required"));
            param.put("property", isProperty ? property.group(1) : null);
            param.put("expression", !value.isEmpty() && !isProperty ? value : null);
            param.put("default", config != null && config.hasAttribute("default-value")
                ? config.getAttribute("default-value").strip()
                : null);
            param.put("deprecated", child(parameter, "deprecated") != null ? "true" : null);
            entries.add(entry(Kind.PARAM, goal + "." + name, param));
        }
    }

    private static Entry entry(Kind kind, String name, Map<String, String> attributes) {
        attributes.values().removeIf(v -> v == null);
        return new Entry(kind, name == null ? "" : name, attributes);
    }

    private static DocumentBuilder builder() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        // A descriptor from a remote repository is untrusted input: no external entities or DTDs.
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        // The default handler also prints errors to stderr; the exception carries them already.
        builder.setErrorHandler(new DefaultHandler());
        return builder;
    }

    private static String localName(Node node) {
        return node.getLocalName() != null ? node.getLocalName() : node.getNodeName();
    }

    private static Element child(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && name.equals(localName(element))) {
                return element;
            }
        }
        return null;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> list = new ArrayList<>();
        if (parent == null) {
            return list;
        }
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && (name == null || name.equals(localName(element)))) {
                list.add(element);
            }
        }
        return list;
    }

    private static String text(Element parent, String name) {
        Element element = child(parent, name);
        return element != null ? element.getTextContent().strip() : null;
    }
}
