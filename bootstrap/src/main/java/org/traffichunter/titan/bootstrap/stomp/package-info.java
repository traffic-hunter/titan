/**
 * Builds STOMP servers from {@link org.traffichunter.titan.bootstrap.ServerSettings}.
 *
 * <p>These are the {@link org.traffichunter.titan.bootstrap.spi.NetworkServerEngineProvider}
 * implementations for STOMP over {@code tcp} and {@code websocket}. They are registered
 * through {@link java.util.ServiceLoader} like any other provider and return a managed
 * lifecycle wrapper.</p>
 *
 * @author yun
 */
@NullMarked
package org.traffichunter.titan.bootstrap.stomp;

import org.jspecify.annotations.NullMarked;
