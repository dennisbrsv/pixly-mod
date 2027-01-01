package dev.pixly.loader;

import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Proxy;

/**
 * Lightweight Fabric LanguageAdapter that lazily resolves optional entrypoints (such as ModMenu)
 * from the jar dynamically added to KnotClassLoader during preLaunch.
 */
public final class PixlyDelegateAdapter implements LanguageAdapter {
    private static final Logger LOGGER = LoggerFactory.getLogger("PixlyLoader");

    @Override
    @SuppressWarnings("unchecked")
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        try {
            ClassLoader cl = type.getClassLoader();
            if (cl == null) {
                cl = PixlyDelegateAdapter.class.getClassLoader();
            }
            Class<?> target = Class.forName(value, true, cl);
            Object instance = target.getDeclaredConstructor().newInstance();
            return type.cast(instance);
        } catch (Throwable t) {
            LOGGER.debug("Optional delegated entrypoint '{}' not available ({}), returning safe no-op.", value, t.getMessage());
            if (type.isInterface()) {
                return (T) Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[]{type},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "toString" -> "PixlyNoOpDelegate(" + value + ")";
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == (args != null && args.length > 0 ? args[0] : null);
                            default -> null;
                        }
                );
            }
            throw new LanguageAdapterException("Could not resolve delegated entrypoint " + value, t);
        }
    }
}
