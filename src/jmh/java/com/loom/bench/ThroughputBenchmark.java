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
 * Measures single-threaded LIMIT order throughput by alternating BID/ASK at the same price.
 * Each benchmark invocation produces one matched trade pair, exercising the full match loop.
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(1)
@State(Scope.Thread)
public class ThroughputBenchmark {

    private MatchingEngine engine;

    @Setup(Level.Iteration)
    public void setup() {
        engine = new MatchingEngine();
    }

    @Benchmark
    public void alternatingLimitOrders() {
        engine.submit(OrderType.LIMIT, Side.BID, 10050L, 100);
        engine.submit(OrderType.LIMIT, Side.ASK, 10050L, 100);
    }
}
