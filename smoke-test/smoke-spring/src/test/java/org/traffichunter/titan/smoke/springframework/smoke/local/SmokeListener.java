package org.traffichunter.titan.smoke.springframework.smoke.local;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.springframework.boot.test.context.TestComponent;
import org.traffichunter.titan.springframework.stomp.annotation.TitanListener;

@TestComponent
final class SmokeListener {

    static final String DESTINATION = "/queue/smoke-local/listener";
    static final String ORDER_DESTINATION = "/queue/smoke-local/orders";

    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private final BlockingQueue<Order> orders = new LinkedBlockingQueue<>();

    @TitanListener(destination = DESTINATION)
    public void onMessage(String payload) {
        received.add(payload);
    }

    @TitanListener(destination = ORDER_DESTINATION)
    public void onOrder(Order order) {
        orders.add(order);
    }

    void clear() {
        received.clear();
        orders.clear();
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
