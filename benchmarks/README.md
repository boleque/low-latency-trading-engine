# Benchmarks

JMH benchmarks of the order book (`OnHeapOrderBook`).

- `OrderBookPriceSearchBenchmark`: one add and one delete of an order, at an existing price level (`existingLevel`) or at a new one (`newLevel`). It compares values of `linear-search-levels`.
- `OrderBookModifyBenchmark`: quantity change of an order.

## How to run

Requires JDK 21. From the project root:

```bash
mvn package -DskipTests -pl benchmarks -am

# quick check, about a minute; the numbers are not reliable
java -jar benchmarks/target/benchmarks.jar -f 1 -wi 3 -w 200ms -i 3 -r 200ms -p levels=25

# the settings of the report below, about 10 minutes
java -jar benchmarks/target/benchmarks.jar -f 2 -wi 3 -w 500ms -i 5 -r 500ms -prof gc
```

Close other heavy programs and connect the power supply before measuring.

## Results

28 December 2026, Apple M2, 16 GB, macOS 26.7.5, Temurin 21.0.12.1, on battery power.

Average time of one add and one delete, ns, less is better. The book has 25 levels on each side, as many orders as `gateway-in` subscribes to. The columns show where the orders arrive: only at the best level, at random among the 5 best, or among all 25.

**New price level**

| `linear-search-levels` | best | 5 best | all 25 |
|---|---|---|---|
| 0 (binary search only) | 50 | 91 | 110 |
| 4 | 36 | 74 | 105 |
| **8 (current)** | 36 | 68 | 102 |
| 16 | 37 | 67 | 94 |
| 32 (linear search only) | 36 | 68* | **88** |

**Existing price level**

| `linear-search-levels` | best | 5 best | all 25 |
|---|---|---|---|
| 0 (binary search only) | 27* | 43 | 50 |
| 4 | 23 | 31 | 45 |
| **8 (current)** | 24 | 29 | 42 |
| 16 | 23 | 28 | 35 |
| 32 (linear search only) | 24 | 27 | **31** |

\* Measured again with 3 forks: the error of the first measurement was above 20%.

A quantity change takes 5.7 ns with 25 levels and 7.4 ns with 1000: it finds the order by id and does not search for the price.

### Single price search in `addOrder` (#14)

The benchmark helped to find that `addOrder` searched for a new price twice. The new price level before and after the fix, `linear-search-levels: 8`:

| Levels in the book | Orders arrive at | Before, ns | After, ns | |
|---|---|---|---|---|
| 25 | 5 best | 74 | 68 | −8% |
| 25 | all 25 | 116 | 102 | −12% |
| 1000 | 5 best | 74 | 71 | −4% |
| 1000 | 25 best | 153 | 129 | −16% |

At the best level the difference is within the noise.

## Conclusions

- **No garbage.** All benchmarks allocate about 0 B/op (at most 0.002), so the object pools work.
- **The linear part of the search pays off.** With 8 levels it is 7–32% faster than binary search alone, most of all near the best price.
- **32 is better than 8 for a 25-level book** when orders arrive at any depth: 14% faster for a new level and 26% for an existing one. Near the best price there is no clear difference.
- **The effect on the whole system is small:** the gain is about 10–15 ns per add and delete.

## Limitations

- The same code differs by up to 10% between runs, so smaller differences prove nothing.
- Prices deeper than 25 levels are not measured. In a deep book 32 may be slower than 8 for them.
- The benchmark always uses the same order id, so the lookup by id is as fast as it can be. Real orders will be slower.
- The numbers compare the variants with each other. On a server the absolute values will be different.
