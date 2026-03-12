package com.loom;

import com.loom.book.OrderBook;
import com.loom.book.PriceLevel;
import com.loom.engine.MatchingEngine;
import com.loom.model.OrderType;
import com.loom.model.Side;
import com.loom.model.Trade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public final class Main {

    public static void main(String[] args) {
        MatchingEngine engine = new MatchingEngine();
        Scanner scanner = new Scanner(System.in);

        System.out.println("Loom Order Matching Engine");
        System.out.println("Commands:");
        System.out.println("  LIMIT BID <price> <qty>");
        System.out.println("  LIMIT ASK <price> <qty>");
        System.out.println("  MARKET BID <qty>");
        System.out.println("  MARKET ASK <qty>");
        System.out.println("  CANCEL <orderId>");
        System.out.println("  QUIT");
        System.out.println();

        while (scanner.hasNextLine()) {
            String line = scanner.nextLine().trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.equalsIgnoreCase("QUIT")) {
                break;
            }

            try {
                List<Trade> trades = parseAndExecute(line, engine);
                for (Trade trade : trades) {
                    System.out.printf("TRADE  id=%d  maker=%d  taker=%d  price=%s  qty=%d%n",
                            trade.tradeId(),
                            trade.makerOrderId(),
                            trade.takerOrderId(),
                            formatPrice(trade.price()),
                            trade.quantity());
                }
                printBook(engine.getOrderBook());
            } catch (Exception e) {
                System.err.println("Error: " + e.getMessage());
            }
        }
    }

    private static List<Trade> parseAndExecute(String line, MatchingEngine engine) {
        String[] parts = line.split("\\s+");
        String cmd = parts[0].toUpperCase();

        return switch (cmd) {
            case "LIMIT" -> {
                Side side = Side.valueOf(parts[1].toUpperCase());
                long price = Long.parseLong(parts[2]);
                long qty = Long.parseLong(parts[3]);
                yield engine.submit(OrderType.LIMIT, side, price, qty);
            }
            case "MARKET" -> {
                Side side = Side.valueOf(parts[1].toUpperCase());
                long qty = Long.parseLong(parts[2]);
                yield engine.submit(OrderType.MARKET, side, 0L, qty);
            }
            case "CANCEL" -> {
                long orderId = Long.parseLong(parts[1]);
                yield engine.cancel(orderId);
            }
            default -> throw new IllegalArgumentException("Unknown command: " + cmd);
        };
    }

    private static void printBook(OrderBook book) {
        System.out.println("--- ORDER BOOK ---");

        // ASK side: print top 5 ask levels, highest first for visual ladder display
        System.out.println("ASK (sell):");
        List<Map.Entry<Long, PriceLevel>> askEntries = new ArrayList<>(book.getAsks().entrySet());
        int askDisplay = Math.min(5, askEntries.size());
        if (askDisplay == 0) {
            System.out.println("  (empty)");
        } else {
            // Display in descending price order (worst to best ask, visually above spread)
            for (int i = askDisplay - 1; i >= 0; i--) {
                Map.Entry<Long, PriceLevel> entry = askEntries.get(i);
                System.out.printf("  %s  qty=%d%n",
                        formatPrice(entry.getKey()),
                        entry.getValue().totalQuantity.get());
            }
        }

        // BID side: print top 5 bid levels, highest first (natural order of reverse map)
        System.out.println("BID (buy):");
        int bidCount = 0;
        for (Map.Entry<Long, PriceLevel> entry : book.getBids().entrySet()) {
            if (bidCount >= 5) {
                break;
            }
            System.out.printf("  %s  qty=%d%n",
                    formatPrice(entry.getKey()),
                    entry.getValue().totalQuantity.get());
            bidCount++;
        }
        if (bidCount == 0) {
            System.out.println("  (empty)");
        }

        System.out.println("------------------");
        System.out.println();
    }

    /** Formats a long tick price (e.g. 10050) as a dollar string (e.g. $100.50). */
    static String formatPrice(long ticks) {
        return String.format("$%d.%02d", ticks / 100, ticks % 100);
    }
}
