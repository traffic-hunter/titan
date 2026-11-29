package org.traffichunter.titan.core.spi;

import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;
import org.traffichunter.titan.bootstrap.GlobalShutdownHook;
import org.traffichunter.titan.bootstrap.Ordered;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.util.OptionKey;

/**
 * Starts a runtime extension, such as fanout or monitoring, before any server starts.
 *
 * <p>{@link #getOrder()} sets both when the launcher runs and when its resources close.
 * Lower values run first and close first. Servers stop at
 * {@link GlobalShutdownHook#SERVER_ORDER}, so use {@link GlobalShutdownHook#DISPATCH_ORDER}
 * to close before them or {@link GlobalShutdownHook#RUNTIME_ORDER} to close after them.</p>
 */
public interface RuntimeLauncher extends Ordered {

    static List<RuntimeLauncher> load() {
        return ServiceLoader.load(RuntimeLauncher.class, RuntimeLauncher.class.getClassLoader())
                .stream()
                .map(ServiceLoader.Provider::get)
                .sorted(Comparator.comparingInt(RuntimeLauncher::getOrder))
                .toList();
    }

    @Override
    default int getOrder() {
        return GlobalShutdownHook.RUNTIME_ORDER;
    }

    /** Keys this launcher reads from server options. */
    default List<OptionKey<?>> optionKeys() {
        return List.of();
    }

    /**
     * Runs once, after every server is created and before any of them starts.
     *
     * <p>Titan closes the returned resources, in list order within this launcher's step.
     * If this method throws, it must first close whatever it opened.</p>
     */
    List<AutoCloseable> start(Settings settings, List<ConfiguredServer> servers);
}
