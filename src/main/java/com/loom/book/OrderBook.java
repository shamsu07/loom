package com.loom.book;

import com.loom.model.Side;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Two-sided price-time priority order book backed by {@link ConcurrentSkipListMap}.
 *
 * <ul>
 *   <li>BID side uses a reverse comparator so {@code firstEntry()} always returns the highest bid.
 *   <li>ASK side uses natural order so {@code firstEntry()} always returns the lowest ask.
 * </ul>
 *
 * <p>Price levels are lazily created on first order insertion and eagerly removed when empty,
 * keeping the skip-list compact. All structural mutations are performed through the atomic
 * {@link ConcurrentSkipListMap#computeIfAbsent} and {@link ConcurrentSkipListMap#computeIfPresent}
 * operations — no {@code synchronized} or external locking is used.
 */
public final class OrderBook {

    // BID side: highest price first (reverse natural order)
    private final ConcurrentSkipListMap<Long, PriceLevel> bids =
            new ConcurrentSkipListMap<>(Comparator.reverseOrder());

    // ASK side: lowest price first (natural order)
    private final ConcurrentSkipListMap<Long, PriceLevel> asks =
            new ConcurrentSkipListMap<>();

    public ConcurrentSkipListMap<Long, PriceLevel> getSide(Side side) {
        return side == Side.BID ? bids : asks;
    }

    /**
     * Returns the existing PriceLevel for the given side and price, creating it lazily if absent.
     * Uses computeIfAbsent which is atomic in ConcurrentSkipListMap.
     */
    public PriceLevel getOrCreateLevel(Side side, long price) {
        return getSide(side).computeIfAbsent(price, PriceLevel::new);
    }

    /**
     * Removes the PriceLevel at the given price from the given side if and only if it is empty.
     * Uses computeIfPresent for atomic conditional removal.
     */
    public void removeLevelIfEmpty(Side side, long price) {
        getSide(side).computeIfPresent(price, (p, level) -> level.isEmpty() ? null : level);
    }

    /**
     * Returns the best price level for the given side (highest bid, lowest ask), or empty.
     */
    public Optional<PriceLevel> bestLevel(Side side) {
        Map.Entry<Long, PriceLevel> entry = getSide(side).firstEntry();
        return entry == null ? Optional.empty() : Optional.of(entry.getValue());
    }

    public ConcurrentSkipListMap<Long, PriceLevel> getBids() {
        return bids;
    }

    public ConcurrentSkipListMap<Long, PriceLevel> getAsks() {
        return asks;
    }
}
