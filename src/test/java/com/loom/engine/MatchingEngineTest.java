package com.loom.engine;

import com.loom.model.OrderStatus;
import com.loom.model.OrderType;
import com.loom.model.Side;
import com.loom.model.Trade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MatchingEngineTest {

    private MatchingEngine engine;

    @BeforeEach
    void setUp() {
        engine = new MatchingEngine();
    }

    /** Full fill: BID and ASK at same price, equal qty -> both FILLED, one Trade. */
    @Test
    void fullFill_bidAndAskSamePriceSameQty() {
        engine.submit(OrderType.LIMIT, Side.ASK, 10050, 100);
        List<Trade> trades = engine.submit(OrderType.LIMIT, Side.BID, 10050, 100);

        assertEquals(1, trades.size());
        Trade trade = trades.get(0);
        assertEquals(10050, trade.price());
        assertEquals(100, trade.quantity());

        // Both sides of the book should be empty after a full fill
        assertTrue(engine.getOrderBook().getAsks().isEmpty(), "Ask side should be empty after full fill");
        assertTrue(engine.getOrderBook().getBids().isEmpty(), "Bid side should be empty after full fill");

        // Both orders must have FILLED status; orders are kept in registry after fill (audit trail)
        // orderId=1 is the ASK (maker), orderId=2 is the BID (taker)
        engine.getRegistry().find(1L).ifPresentOrElse(
                o -> assertEquals(OrderStatus.FILLED, o.status, "ASK maker should be FILLED"),
                () -> fail("ASK order should remain in registry after fill"));
        engine.getRegistry().find(2L).ifPresentOrElse(
                o -> assertEquals(OrderStatus.FILLED, o.status, "BID taker should be FILLED"),
                () -> fail("BID order should remain in registry after fill"));
    }

    /** Partial fill: BID qty > ASK qty -> BID stays PARTIAL in book, one Trade. */
    @Test
    void partialFill_bidQtyGreaterThanAskQty() {
        engine.submit(OrderType.LIMIT, Side.ASK, 10050, 50);
        List<Trade> trades = engine.submit(OrderType.LIMIT, Side.BID, 10050, 100);

        assertEquals(1, trades.size());
        assertEquals(50, trades.get(0).quantity());

        // ASK is fully consumed
        assertTrue(engine.getOrderBook().getAsks().isEmpty(), "Ask side should be empty");

        // BID remainder of 50 rests in book
        assertFalse(engine.getOrderBook().getBids().isEmpty(), "Bid side should have resting remainder");
        assertEquals(50, engine.getOrderBook().getBids().firstEntry().getValue().totalQuantity.get());

        // The BID order that was registered should have PARTIAL status and quantity=50
        // orderId 1 is the ASK, orderId 2 is the BID
        engine.getRegistry().find(2L).ifPresentOrElse(
                o -> {
                    assertEquals(OrderStatus.PARTIAL, o.status);
                    assertEquals(50, o.quantity);
                },
                () -> fail("BID order should still be in registry as resting order"));
    }

    /** Walk the book: one MARKET order consumes 3 price levels -> 3 Trades. */
    @Test
    void walkTheBook_marketOrderConsumesThreePriceLevels() {
        engine.submit(OrderType.LIMIT, Side.ASK, 10010, 100);
        engine.submit(OrderType.LIMIT, Side.ASK, 10020, 100);
        engine.submit(OrderType.LIMIT, Side.ASK, 10030, 100);

        List<Trade> trades = engine.submit(OrderType.MARKET, Side.BID, 0, 300);

        assertEquals(3, trades.size());
        assertEquals(10010, trades.get(0).price());
        assertEquals(10020, trades.get(1).price());
        assertEquals(10030, trades.get(2).price());
        assertTrue(engine.getOrderBook().getAsks().isEmpty(), "All ask levels should be consumed");
    }

    /** Cancel: add order, cancel it -> book empty, status CANCELLED. */
    @Test
    void cancel_orderRemovedFromBook() {
        List<Trade> initial = engine.submit(OrderType.LIMIT, Side.BID, 10050, 100);
        assertTrue(initial.isEmpty(), "No trades should result from a lone limit order");
        assertFalse(engine.getOrderBook().getBids().isEmpty(), "BID should be in book");

        // orderId 1 is the first order submitted
        engine.cancel(1L);

        assertTrue(engine.getOrderBook().getBids().isEmpty(), "Book should be empty after cancel");
        assertTrue(engine.getRegistry().find(1L).isEmpty(), "Order should be removed from registry");
    }

    /** Price priority: lower ASK always matched before higher ASK. */
    @Test
    void pricePriority_lowerAskMatchedFirst() {
        engine.submit(OrderType.LIMIT, Side.ASK, 10060, 100);
        engine.submit(OrderType.LIMIT, Side.ASK, 10050, 100);

        List<Trade> trades = engine.submit(OrderType.LIMIT, Side.BID, 10060, 100);

        assertEquals(1, trades.size());
        assertEquals(10050, trades.get(0).price(), "Lower ask price should be matched first");
    }

    /**
     * Time priority: at same price, earlier BID matched before later BID.
     * Uses nanoTime-based timestamps set at Order construction.
     */
    @Test
    void timePriority_earlierBidMatchedFirst() throws InterruptedException {
        // orderId 1: first BID (earlier timestamp)
        engine.submit(OrderType.LIMIT, Side.BID, 10050, 50);
        Thread.sleep(2); // ensure distinct nanoTime timestamps
        // orderId 2: second BID (later timestamp)
        engine.submit(OrderType.LIMIT, Side.BID, 10050, 50);

        // orderId 3: ASK that matches exactly one BID lot
        List<Trade> trades = engine.submit(OrderType.LIMIT, Side.ASK, 10050, 50);

        assertEquals(1, trades.size());
        assertEquals(1L, trades.get(0).makerOrderId(), "Earlier BID (orderId=1) should be matched first");
    }

    /** MARKET order exhausts book -> remaining qty cancelled, no exception. */
    @Test
    void marketOrderExhaustsBook_remainingCancelled() {
        engine.submit(OrderType.LIMIT, Side.ASK, 10050, 100);

        List<Trade> trades = engine.submit(OrderType.MARKET, Side.BID, 0, 200);

        assertEquals(1, trades.size(), "Only one trade for the available 100 units");
        assertEquals(100, trades.get(0).quantity());
        assertTrue(engine.getOrderBook().getAsks().isEmpty(), "Ask side should be fully consumed");

        // The MARKET order (orderId=2) should have CANCELLED status for its unfilled remainder
        engine.getRegistry().find(2L).ifPresentOrElse(
                o -> assertEquals(OrderStatus.CANCELLED, o.status, "Unfilled market order should be CANCELLED"),
                () -> fail("Market order should be in registry"));
    }
}
