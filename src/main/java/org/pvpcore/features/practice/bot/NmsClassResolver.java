package org.pvpcore.features.practice.bot;

/** Indirection over class loading so NMS lookups can be tested without a server. */
@FunctionalInterface
public interface NmsClassResolver {

    Class<?> resolve(String binaryName) throws ClassNotFoundException;

    static NmsClassResolver defaultResolver(ClassLoader loader) {
        ClassLoader effective = loader == null ? NmsClassResolver.class.getClassLoader() : loader;
        return name -> Class.forName(name, false, effective);
    }
}
