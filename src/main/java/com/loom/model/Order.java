package com.loom.model;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * A single order in the matching engine.
 *
 * <p>Immutable identity fields ({@code orderId}, {@code side}, {@code type}, {@code price},
 * {@code originalQuantity}, {@code timestamp}) are {@code final}. Mutable state fields
 * ({@code quantity}, {@code status}) are {@code volatile} and updated exclusively via the
 * CAS methods backed by {@link java.lang.invoke.VarHandle}, keeping the hot path lock-free.
 *
 * <p>Prices are integer ticks (e.g. {@code 10050} = $100.50). No floating-point anywhere.
 */
public final class Order {

    private static final VarHandle QUANTITY;
    private static final VarHandle STATUS;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            QUANTITY = lookup.findVarHandle(Order.class, "quantity", long.class);
            STATUS = lookup.findVarHandle(Order.class, "status", OrderStatus.class);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public final long orderId;
    public final Side side;
    public final OrderType type;
    public final long price;
    public final long originalQuantity;
    public final long timestamp;
    public volatile long quantity;
    public volatile OrderStatus status;

    public Order(long orderId, Side side, OrderType type, long price, long quantity) {
        this.orderId = orderId;
        this.side = side;
        this.type = type;
        this.price = price;
        this.originalQuantity = quantity;
        this.quantity = quantity;
        this.timestamp = System.nanoTime();
        this.status = OrderStatus.NEW;
    }

    /**
     * CAS on quantity field. Required for lock-free decrement during matching.
     */
    public boolean casQuantity(long expected, long update) {
        return QUANTITY.compareAndSet(this, expected, update);
    }

    /**
     * CAS on status field. Required for lock-free status transitions.
     */
    public boolean casStatus(OrderStatus expected, OrderStatus update) {
        return STATUS.compareAndSet(this, expected, update);
    }
}
