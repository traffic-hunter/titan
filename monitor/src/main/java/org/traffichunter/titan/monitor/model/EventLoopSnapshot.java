package org.traffichunter.titan.monitor.model;

/**
 * The event loops of one type across every server and client in the process.
 *
 * @param count running event loops
 * @param maxPendingTasks tasks waiting in the longest queue among them
 * @author yun
 */
public record EventLoopSnapshot(long count, long maxPendingTasks) {
}
