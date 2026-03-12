package com.loom.registry;

import com.loom.model.Order;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * O(1) order lookup table backed by {@link ConcurrentHashMap}.
 *
 * <p>Every submitted order is registered here immediately. Filled orders are intentionally kept
 * for audit purposes — they are never removed on fill. Only a successful CANCEL removes an entry.
 */
public final class OrderRegistry {

    private final ConcurrentHashMap<Long, Order> registry = new ConcurrentHashMap<>();

    public void register(Order order) {
        registry.put(order.orderId, order);
    }

    public Optional<Order> find(long orderId) {
        return Optional.ofNullable(registry.get(orderId));
    }

    /**
     * Removes the order. Called only on CANCEL — filled orders are kept for audit.
     */
    public void remove(long orderId) {
        registry.remove(orderId);
    }
}
