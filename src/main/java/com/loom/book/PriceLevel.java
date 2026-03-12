package com.loom.book;

import com.loom.model.Order;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A single price level in the order book.
 *
 * <p>{@code totalQuantity} is an {@link java.util.concurrent.atomic.AtomicLong} maintained via
 * CAS so that concurrent matchers and cancels can adjust it without locks. {@code orders} is a
 * {@link java.util.concurrent.ConcurrentLinkedQueue} that preserves FIFO insertion order,
 * implementing time-priority within the price level.
 *
 * <p>A level is considered empty when {@code totalQuantity <= 0} and is eagerly removed from
 * the book map at that point.
 */
public final class PriceLevel {

    public final long price;
    public final AtomicLong totalQuantity;
    public final ConcurrentLinkedQueue<Order> orders;

    public PriceLevel(long price) {
        this.price = price;
        this.totalQuantity = new AtomicLong(0);
        this.orders = new ConcurrentLinkedQueue<>();
    }

    public boolean isEmpty() {
        return totalQuantity.get() <= 0;
    }
}
