package com.loom.book;

import com.loom.model.Order;
import com.loom.model.OrderType;
import com.loom.model.Side;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrderBookTest {

    private OrderBook book;

    @BeforeEach
    void setUp() {
        book = new OrderBook();
    }

    @Test
    void bidSide_highestPriceFirst() {
        PriceLevel low = book.getOrCreateLevel(Side.BID, 10050);
        low.totalQuantity.set(100);
        low.orders.offer(new Order(1, Side.BID, OrderType.LIMIT, 10050, 100));

        PriceLevel high = book.getOrCreateLevel(Side.BID, 10060);
        high.totalQuantity.set(50);
        high.orders.offer(new Order(2, Side.BID, OrderType.LIMIT, 10060, 50));

        assertEquals(10060L, book.getBids().firstKey(), "Highest BID price should be first");
    }

    @Test
    void askSide_lowestPriceFirst() {
        PriceLevel high = book.getOrCreateLevel(Side.ASK, 10060);
        high.totalQuantity.set(100);
        high.orders.offer(new Order(1, Side.ASK, OrderType.LIMIT, 10060, 100));

        PriceLevel low = book.getOrCreateLevel(Side.ASK, 10050);
        low.totalQuantity.set(50);
        low.orders.offer(new Order(2, Side.ASK, OrderType.LIMIT, 10050, 50));

        assertEquals(10050L, book.getAsks().firstKey(), "Lowest ASK price should be first");
    }

    @Test
    void removeLevelIfEmpty_removesWhenEmpty() {
        PriceLevel level = book.getOrCreateLevel(Side.ASK, 10050);
        level.totalQuantity.set(0);

        book.removeLevelIfEmpty(Side.ASK, 10050);

        assertTrue(book.getAsks().isEmpty(), "Empty level should be removed");
    }

    @Test
    void removeLevelIfEmpty_keepsNonEmpty() {
        PriceLevel level = book.getOrCreateLevel(Side.ASK, 10050);
        level.totalQuantity.set(100);

        book.removeLevelIfEmpty(Side.ASK, 10050);

        assertFalse(book.getAsks().isEmpty(), "Non-empty level should remain");
    }

    @Test
    void bestLevel_returnsEmptyWhenBookEmpty() {
        assertTrue(book.bestLevel(Side.BID).isEmpty(), "bestLevel should be empty on empty book");
        assertTrue(book.bestLevel(Side.ASK).isEmpty(), "bestLevel should be empty on empty book");
    }

    @Test
    void bestLevel_returnsBestBid() {
        book.getOrCreateLevel(Side.BID, 10050).totalQuantity.set(10);
        book.getOrCreateLevel(Side.BID, 10060).totalQuantity.set(10);

        assertEquals(10060L, book.bestLevel(Side.BID).get().price, "bestLevel should return highest BID");
    }

    @Test
    void bestLevel_returnsBestAsk() {
        book.getOrCreateLevel(Side.ASK, 10060).totalQuantity.set(10);
        book.getOrCreateLevel(Side.ASK, 10050).totalQuantity.set(10);

        assertEquals(10050L, book.bestLevel(Side.ASK).get().price, "bestLevel should return lowest ASK");
    }
}
