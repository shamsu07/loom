package com.loom.bench;

import com.loom.engine.MatchingEngine;
import com.loom.model.OrderType;
import com.loom.model.Side;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import java.util.concurrent.TimeUnit;

/**
 * Measures MARKET order throughput against a pre-populated order book.
 * Each iteration consumes one unit from the best ask and immediately replenishes it.
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(1)
@State(Scope.Thread)
public class MarketOrderBenchmark {

    private MatchingEngine engine;

    @Setup(Level.Iteration)
    public void setup() {
        engine = new MatchingEngine();
        // Pre-populate book with 1000 ASK levels at distinct prices
        for (int i = 0; i < 1000; i++) {
            engine.submit(OrderType.LIMIT, Side.ASK, 10000L + i, 1000);
        }
    }

    @Benchmark
    public void marketOrderHammer() {
        // Consume one unit from the best ask
        engine.submit(OrderType.MARKET, Side.BID, 0L, 1);
        // Replenish to keep the book populated across iterations
        engine.submit(OrderType.LIMIT, Side.ASK, 10000L, 1);
    }
}
