/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise.contract;

import java.io.Closeable;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.List;

/**
 * The classes of the plugin being built and of its runtime dependencies, to read the contract parts that
 * {@code plugin.xml} only names by type, such as the constants of an enum parameter.
 *
 * <p>
 * The class loader sees only the given class path and the JDK: its parent is the platform class loader, so neither
 * pinkypromise's own classes nor Maven's leak in. Classes are loaded without being initialized, so loading runs no
 * code of the plugin; only {@link DefaultReader} does, to read the defaults of properties. Close it when done, which
 * releases the JARs.
 * </p>
 * <p>
 * The runtime class path of a plugin leaves out Maven's API, which is {@code provided}. A Mojo class cannot be loaded
 * without its superclass {@code AbstractMojo}, so a class loader may get a fallback: the class loader of Maven's API,
 * asked only for a class the class path does not have, as Maven's plugin realm imports it from Maven's core. Its
 * classes are never {@linkplain #defines(Class) defined} by the class path, so they are not part of the contract.
 * </p>
 */
public final class ProjectClasses implements Closeable {

    /** The class loader over the class path. */
    private final URLClassLoader loader;

    /**
     * Creates a class loader over a class path, without a fallback.
     *
     * @param classpath the class directories and JARs, e.g. the project's runtime class path elements
     * @throws IOException when an element cannot be turned into a URL
     */
    public ProjectClasses(List<Path> classpath) throws IOException {
        this(classpath, null);
    }

    /**
     * Creates a class loader over a class path.
     *
     * @param classpath the class directories and JARs, e.g. the project's runtime class path elements
     * @param fallback the class loader asked for a class the class path does not have, e.g. that of Maven's API; or
     * {@code null} for none
     * @throws IOException when an element cannot be turned into a URL
     */
    public ProjectClasses(List<Path> classpath, ClassLoader fallback) throws IOException {
        URL[] urls = new URL[classpath.size()];
        for (int i = 0; i < urls.length; i++) {
            urls[i] = classpath.get(i).toUri().toURL();
        }
        loader = new FallbackLoader(urls, fallback);
    }

    /**
     * Loads a type by its name in {@code plugin.xml}, without initializing it. A nested type may be written with
     * dots ({@code a.b.Outer.Inner}) or as its binary name ({@code a.b.Outer$Inner}).
     *
     * @param typeName the type name
     * @return the class
     * @throws ClassNotFoundException when no class of the name is on the class path
     * @throws LinkageError when the class is there but cannot be loaded, e.g. a superclass is missing
     */
    public Class<?> load(String typeName) throws ClassNotFoundException {
        String name = typeName;
        while (true) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException e) {
                int dot = name.lastIndexOf('.');
                if (dot < 0) {
                    throw new ClassNotFoundException(typeName, e);
                }
                name = name.substring(0, dot) + '$' + name.substring(dot + 1);
            }
        }
    }

    /**
     * Tells whether a class comes from the class path rather than from the JDK. The contract leaves JDK types out, so
     * it does not depend on the JDK that builds the plugin.
     *
     * @param type a class returned by {@link #load(String)}
     * @return {@code true} when the class path defines it
     */
    public boolean defines(Class<?> type) {
        return type.getClassLoader() == loader;
    }

    /**
     * Returns the class loader over the class path, the thread context class loader while code of the plugin runs.
     *
     * @return the class loader
     */
    ClassLoader loader() {
        return loader;
    }

    @Override
    public void close() throws IOException {
        loader.close();
    }

    /** A class loader over URLs that asks a fallback for the classes they do not have. */
    private static final class FallbackLoader extends URLClassLoader {

        /** The class loader asked for a class the URLs do not have, or {@code null}. */
        private final ClassLoader fallback;

        FallbackLoader(URL[] urls, ClassLoader fallback) {
            super("pinkypromise-project", urls, ClassLoader.getPlatformClassLoader());
            this.fallback = fallback;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            try {
                return super.findClass(name);
            } catch (ClassNotFoundException e) {
                if (fallback == null) {
                    throw e;
                }
                return fallback.loadClass(name);
            }
        }
    }
}
