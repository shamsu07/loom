package com.loom.model;

public record Trade(
        long tradeId,
        long makerOrderId,
        long takerOrderId,
        long price,
        long quantity,
        long timestamp) {
}
