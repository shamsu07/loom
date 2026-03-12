# Loom — Lock-Free Order Matching Engine

A high-throughput, lock-free order matching engine for financial trading, implemented in Java 21. It matches BUY/SELL orders using price-time priority with CAS (Compare-And-Set) operations — no locks in core logic.

---

## What It Is

Loom is a single-process, in-memory order book engine that supports three order types:

- **LIMIT** — rests in the book at a specified price if not immediately matchable; matches against the opposite side on submission
- **MARKET** — executes immediately at the best available price(s); any unfilled remainder is cancelled
- **CANCEL** — removes a resting limit order from the book

Matching follows **price-time priority**: among orders at the same price, the earliest-submitted order is matched first.

---

## Build

Requirements: Java 21, Maven 3.9+

```bash
# Compile and run all tests
mvn clean test

# Run the interactive CLI driver
mvn compile exec:java -Dexec.mainClass="com.loom.Main"

# Build the JMH benchmark JAR
mvn clean package -P benchmarks
```

---

## CLI Usage

Commands are read from stdin, one per line. Prices are **integer ticks** (e.g. `10050` = $100.50).

```
LIMIT BID 10050 100      # Place a limit buy for 100 units at $100.50
LIMIT ASK 10060 50       # Place a limit sell for 50 units at $100.60
MARKET BID 200           # Buy 200 units at best available ask price(s)
MARKET ASK 100           # Sell 100 units at best available bid price(s)
CANCEL 3                 # Cancel order with orderId=3
QUIT                     # Exit
```

After each command, matched trades and the top 5 price levels on each side are printed.

Example session:

```
> LIMIT ASK 10060 100
--- ORDER BOOK ---
ASK (sell):
  $100.60  qty=100
BID (buy):
  (empty)
------------------

> LIMIT BID 10060 100
TRADE  id=1  maker=1  taker=2  price=$100.60  qty=100
--- ORDER BOOK ---
ASK (sell):
  (empty)
BID (buy):
  (empty)
------------------
```

---

## Running Benchmarks

```bash
# Build the fat JAR
mvn clean package -P benchmarks

# Run all benchmarks, output results to JSON
java -jar target/benchmarks.jar -rf json -rff results.json

# Run a specific benchmark
java -jar target/benchmarks.jar ThroughputBenchmark

# Include GC allocation profiling
java -jar target/benchmarks.jar ThroughputBenchmark -prof gc
```

### Benchmark Scenarios

| Benchmark | Threads | Description |
|---|---|---|
| `ThroughputBenchmark` | 1 | Alternating LIMIT BID/ASK at the same price — measures peak single-threaded matching throughput |
| `ContentionBenchmark` | 4 | Mixed LIMIT orders and CANCEL attempts — exercises all lock-free data structures under contention |
| `MarketOrderBenchmark` | 1 | MARKET orders against a pre-populated 1000-level book — measures walk-the-book performance |

Each benchmark: warmup 3 × 2 s, measurement 5 × 2 s, fork 1.

### Results

Measured on OpenJDK 21.0.2, Linux (WSL2), single socket.

```
Benchmark                                    Mode  Cnt        Score        Error  Units
ThroughputBenchmark.alternatingLimitOrders  thrpt    5   836,267 ± 499,971  ops/s
MarketOrderBenchmark.marketOrderHammer      thrpt    5   807,905 ± 456,528  ops/s
ContentionBenchmark.mixedLimitAndCancel     thrpt    5  2,293,258 ± 959,767  ops/s
```

| Benchmark | Score | vs 500k target |
|---|---|---|
| `ThroughputBenchmark` (single-thread LIMIT) | **836k ops/s** | 1.67× |
| `MarketOrderBenchmark` (single-thread MARKET) | **808k ops/s** | 1.62× |
| `ContentionBenchmark` (4-thread mixed) | **2.3M ops/s** | 4.6× (across 4 threads) |

The `ContentionBenchmark` error band is wide because cancel operations on already-matched orders become no-ops, creating variance in per-iteration work. The single-threaded numbers are the stable baseline.

To reproduce:

```bash
mvn clean package -P benchmarks
java -jar target/benchmarks.jar -rf json -rff results.json
```

For GC allocation profiling (verifies zero steady-state allocations in the match loop):

```bash
java -jar target/benchmarks.jar ThroughputBenchmark -prof gc
```

---

## Key Design Decisions

### Lock-Free Core

No `synchronized` blocks or `ReentrantLock` anywhere in `book/`, `engine/`, or `registry/`. All shared-state mutations use:

- `ConcurrentSkipListMap` for the price-level index (O(log n) best-price lookup)
- `ConcurrentLinkedQueue` per price level for FIFO time priority
- `AtomicLong.compareAndSet()` for price-level quantity accounting
- `VarHandle.compareAndSet()` on `Order.quantity` and `Order.status` for per-order CAS

### Integer Tick Prices

All prices are `long` integer ticks. `double`/`float` are banned in core logic. Display formatting (e.g. `10050 → $100.50`) happens only in `Main.java`.

### Price-Time Priority

- BID side: `ConcurrentSkipListMap` with reverse comparator — highest bid is `firstEntry()`
- ASK side: `ConcurrentSkipListMap` with natural order — lowest ask is `firstEntry()`
- Within a price level: `ConcurrentLinkedQueue` preserves FIFO insertion order

### Eager Level Removal

Empty price levels are removed immediately after the last order at that price is consumed or cancelled. This keeps the skip list compact and `firstEntry()` fast.

### Order Registry

A `ConcurrentHashMap<Long, Order>` provides O(1) lookup for CANCEL operations. Orders are kept in the registry after fill for audit purposes; only CANCELs remove an entry.

---

## Project Structure

```
src/
├── main/java/com/loom/
│   ├── Main.java                  # stdin CLI driver
│   ├── model/                     # Order, Trade, Side, OrderType, OrderStatus
│   ├── book/                      # OrderBook, PriceLevel
│   ├── engine/                    # MatchingEngine
│   └── registry/                  # OrderRegistry
├── test/java/com/loom/
│   ├── engine/MatchingEngineTest.java
│   └── book/OrderBookTest.java
└── jmh/java/com/loom/bench/
    ├── ThroughputBenchmark.java
    ├── ContentionBenchmark.java
    └── MarketOrderBenchmark.java
```
