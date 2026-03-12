package com.loom.engine;

import com.loom.book.OrderBook;
import com.loom.book.PriceLevel;
import com.loom.model.Order;
import com.loom.model.OrderStatus;
import com.loom.model.OrderType;
import com.loom.model.Side;
import com.loom.model.Trade;
import com.loom.registry.OrderRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free order matching engine implementing price-time priority.
 *
 * <h2>Order types</h2>
 * <ul>
 *   <li><b>LIMIT</b> — matches against the opposite side at the submitted price or better;
 *       any unfilled remainder rests in the book.
 *   <li><b>MARKET</b> — matches at whatever prices are available; any quantity left when the
 *       book is exhausted is silently cancelled (no resting market orders).
 *   <li><b>CANCEL</b> — submitted via {@link #cancel(long)}, not through {@link #submit}.
 * </ul>
 *
 * <h2>Concurrency model</h2>
 * <p>All shared-state mutations are lock-free:
 * <ul>
 *   <li>{@link java.util.concurrent.atomic.AtomicLong#compareAndSet} for sequence counters and
 *       {@link com.loom.book.PriceLevel#totalQuantity}.
 *   <li>{@link java.lang.invoke.VarHandle#compareAndSet} on {@link com.loom.model.Order#quantity}
 *       to claim fill units without double-counting under concurrent matchers.
 *   <li>{@link java.util.concurrent.ConcurrentSkipListMap#remove(Object, Object)} for atomic
 *       conditional level removal.
 * </ul>
 * No {@code synchronized} blocks or {@link java.util.concurrent.locks.Lock} instances are used.
 */
public final class MatchingEngine {

    private final OrderBook orderBook;
    private final OrderRegistry registry;
    private final AtomicLong orderIdSeq = new AtomicLong(1);
    private final AtomicLong tradeIdSeq = new AtomicLong(1);
    private final ConcurrentLinkedQueue<Trade> tradeLog = new ConcurrentLinkedQueue<>();

    public MatchingEngine() {
        this.orderBook = new OrderBook();
        this.registry = new OrderRegistry();
    }

    /**
     * Submits a LIMIT or MARKET order and returns the list of trades produced.
     */
    public List<Trade> submit(OrderType type, Side side, long price, long quantity) {
        long orderId = orderIdSeq.getAndIncrement();
        Order order = new Order(orderId, side, type, price, quantity);
        registry.register(order);
        return process(order);
    }

    /**
     * Cancels a resting order by orderId. Removes it from its PriceLevel queue,
     * decrements totalQuantity via CAS, and removes empty levels eagerly.
     * Returns an empty list (no trades from a cancel).
     */
    public List<Trade> cancel(long orderId) {
        Optional<Order> opt = registry.find(orderId);
        if (opt.isEmpty()) {
            return List.of();
        }

        Order order = opt.get();
        PriceLevel level = orderBook.getSide(order.side).get(order.price);

        if (level != null && level.orders.remove(order)) {
            // CAS-decrement the level's total quantity by the order's remaining quantity
            long remaining = order.quantity;
            long current;
            do {
                current = level.totalQuantity.get();
            } while (!level.totalQuantity.compareAndSet(current, current - remaining));

            orderBook.removeLevelIfEmpty(order.side, order.price);
        }

        order.status = OrderStatus.CANCELLED;
        registry.remove(orderId);
        return List.of();
    }

    private List<Trade> process(Order taker) {
        List<Trade> trades = new ArrayList<>();
        if (taker.type == OrderType.LIMIT) {
            matchLimit(taker, trades);
        } else {
            matchMarket(taker, trades);
        }
        return trades;
    }

    /**
     * Attempts to match a LIMIT order against the opposite side.
     * Any unfilled remainder rests in the book at the submitted price.
     */
    private void matchLimit(Order taker, List<Trade> trades) {
        Side makerSide = taker.side == Side.BID ? Side.ASK : Side.BID;
        ConcurrentSkipListMap<Long, PriceLevel> makerBook = orderBook.getSide(makerSide);

        while (taker.quantity > 0) {
            Map.Entry<Long, PriceLevel> bestEntry = makerBook.firstEntry();
            if (bestEntry == null) {
                break;
            }

            long bestPrice = bestEntry.getKey();
            // Price-crossing check: BID crosses if best ask <= taker price;
            //                       ASK crosses if best bid >= taker price.
            if (taker.side == Side.BID && bestPrice > taker.price) {
                break;
            }
            if (taker.side == Side.ASK && bestPrice < taker.price) {
                break;
            }

            PriceLevel level = bestEntry.getValue();
            fillAgainstLevel(taker, level, bestPrice, trades);

            if (level.isEmpty()) {
                // Atomically remove only if it is still the same empty level
                makerBook.remove(bestPrice, level);
            }
        }

        if (taker.quantity > 0) {
            // Resting remainder goes into the book
            PriceLevel level = orderBook.getOrCreateLevel(taker.side, taker.price);
            level.orders.offer(taker);
            long current;
            do {
                current = level.totalQuantity.get();
            } while (!level.totalQuantity.compareAndSet(current, current + taker.quantity));
        }
    }

    /**
     * Matches a MARKET order against the opposite side, walking all price levels.
     * Any quantity not filled when the book is exhausted is cancelled.
     */
    private void matchMarket(Order taker, List<Trade> trades) {
        Side makerSide = taker.side == Side.BID ? Side.ASK : Side.BID;
        ConcurrentSkipListMap<Long, PriceLevel> makerBook = orderBook.getSide(makerSide);

        while (taker.quantity > 0) {
            Map.Entry<Long, PriceLevel> bestEntry = makerBook.firstEntry();
            if (bestEntry == null) {
                break;
            }

            long bestPrice = bestEntry.getKey();
            PriceLevel level = bestEntry.getValue();
            fillAgainstLevel(taker, level, bestPrice, trades);

            if (level.isEmpty()) {
                makerBook.remove(bestPrice, level);
            }
        }

        if (taker.quantity > 0) {
            // Book exhausted — cancel remaining quantity
            taker.status = OrderStatus.CANCELLED;
        }
    }

    /**
     * Fills the taker against orders queued at a single PriceLevel.
     * Uses CAS on Order.quantity via VarHandle to prevent double-fills under contention.
     * Trades are filled at fillPrice (maker's price — price-time priority).
     *
     * <p>No objects other than Trade records are allocated in this loop.
     */
    private void fillAgainstLevel(Order taker, PriceLevel level, long fillPrice, List<Trade> trades) {
        while (taker.quantity > 0) {
            Order maker = level.orders.peek();
            if (maker == null) {
                break;
            }

            long makerQty = maker.quantity;
            if (makerQty == 0) {
                // The thread that won the CAS to zero hasn't removed this order yet.
                // Spin-wait — do NOT poll() here; that would evict the wrong (next) order.
                Thread.onSpinWait();
                continue;
            }

            long fillQty = Math.min(taker.quantity, makerQty);

            // CAS-decrement maker quantity; retry on contention.
            if (!maker.casQuantity(makerQty, makerQty - fillQty)) {
                continue;
            }

            // CAS succeeded — we own fillQty units from this maker.
            taker.quantity -= fillQty;

            // Decrement level total by fillQty via CAS.
            long current;
            do {
                current = level.totalQuantity.get();
            } while (!level.totalQuantity.compareAndSet(current, current - fillQty));

            // Only the thread that drove quantity to zero removes the order.
            if (maker.quantity == 0) {
                maker.status = OrderStatus.FILLED;
                level.orders.remove(maker);
            } else {
                maker.status = OrderStatus.PARTIAL;
            }

            // Update taker status.
            taker.status = taker.quantity == 0 ? OrderStatus.FILLED : OrderStatus.PARTIAL;

            Trade trade = new Trade(
                    tradeIdSeq.getAndIncrement(),
                    maker.orderId,
                    taker.orderId,
                    fillPrice,
                    fillQty,
                    System.nanoTime());
            trades.add(trade);
            tradeLog.offer(trade);
        }
    }

    public ConcurrentLinkedQueue<Trade> getTradeLog() {
        return tradeLog;
    }

    public OrderBook getOrderBook() {
        return orderBook;
    }

    public OrderRegistry getRegistry() {
        return registry;
    }
}
