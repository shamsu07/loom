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
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Measures throughput under 4-thread contention with a mix of LIMIT orders and CANCEL attempts.
 * The shared engine state (ConcurrentSkipListMap, ConcurrentLinkedQueue) is exercised concurrently.
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(1)
@Threads(4)
@State(Scope.Benchmark)
public class ContentionBenchmark {

    private MatchingEngine engine;
    private final AtomicLong counter = new AtomicLong(0);

    @Setup(Level.Iteration)
    public void setup() {
        engine = new MatchingEngine();
        counter.set(0);
    }

    @Benchmark
    public void mixedLimitAndCancel() {
        long n = counter.getAndIncrement();
        if (n % 3 == 0) {
            engine.submit(OrderType.LIMIT, Side.BID, 10050L, 100);
        } else if (n % 3 == 1) {
            engine.submit(OrderType.LIMIT, Side.ASK, 10050L, 100);
        } else {
            // Attempt to cancel an order; may be a no-op if already matched.
            engine.cancel(n - 2);
        }
    }
}
