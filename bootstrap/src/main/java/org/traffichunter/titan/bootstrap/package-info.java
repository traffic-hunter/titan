/**
 * Titan process bootstrap and runtime settings model.
 *
 * <p>This module handles process startup, environment loading, and shutdown
 * hook registration, then builds the runtime from the resolved
 * {@link org.traffichunter.titan.bootstrap.Settings}. Servers and launchers are
 * found through {@link org.traffichunter.titan.bootstrap.spi}, so this module does
 * not depend on protocol implementations.</p>
 *
 * <pre>{@code
 * Titan.main
 *     |
 *     v
 * TitanBootstrap.run(environment path)
 *     |
 *     v
 * ConfigurationInitializer.load()
 *     |
 *     v
 * Settings / ServerSettings
 *     |
 *     v
 * TitanApplication.start(settings)
 * }</pre>
 */
@NullMarked
package org.traffichunter.titan.bootstrap;

import org.jspecify.annotations.NullMarked;
