# Low Latency Trading Engine

A modular Java platform for low-latency trading. The trading engine currently receives market data over Aeron and maintains per-instrument order books.

## Structure

- `transport` — transport contracts (`MessageReceiver`, `MessageHandler`, `SendResult`) and the Aeron receiver.
- `market-data-protocol` — SBE schema for market data messages, `MarketDataPublisher` (encoding) and `MarketDataAdapter` (decoding and dispatch to `MarketDataListener`).
- `trading-engine` — Spring Boot application: Aeron subscription, `MarketDataAgent` and `OrderBookUpdater` applying market data to the order books.
  - `orderbook` — `OnHeapOrderBook` with pooled orders and price levels kept in sorted arrays, and `OrderBookManager` with per-instrument books, snapshot and incremental synchronization, sequence number checks.
  - `strategy` — strategy contracts: `Strategy`, `SignalListener`, `Direction`.

## Build

Requires JDK 21 and Maven 3.9+.

```bash
mvn verify
```

The root `pom.xml` builds all Java modules in dependency order.
