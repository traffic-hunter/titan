package org.traffichunter.titan.smoke.springframework.smoke.local;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.springframework.boot.test.context.TestComponent;
import org.traffichunter.titan.springframework.stomp.annotation.TitanListener;

@TestComponent
final class SmokeListener {

    static final String DESTINATION = "/queue/smoke-local/listener";
    static final String ORDER_DESTINATION = "/queue/smoke-local/orders";

    static final String PATTERN = "/queue/smoke-local/pattern/*";

    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private final BlockingQueue<Order> orders = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> matched = new LinkedBlockingQueue<>();

    @TitanListener(destination = DESTINATION)
    public void onMessage(String payload) {
        received.add(payload);
    }

    @TitanListener(destination = ORDER_DESTINATION)
    public void onOrder(Order order) {
        orders.add(order);
    }

    @TitanListener(destination = PATTERN)
    public void onMatched(String payload) {
        matched.add(payload);
    }

    void clear() {
        received.clear();
        orders.clear();
        matched.clear();
    }

    BlockingQueue<String> matched() {
        return matched;
    }

    BlockingQueue<Order> orders() {
        return orders;
    }

    public record Order(long id, String item) {
    }

    BlockingQueue<String> received() {
        return received;
    }
}
